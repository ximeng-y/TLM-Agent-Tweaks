package com.xm2nd.tlmagenttweaks.common;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * token 用量统计引擎（线程安全）。
 * <p>
 * 记录来自 LLM 回调线程（{@link #record}），查询与落盘在服务端主线程。
 * 聚合粒度：(天, 玩家, 站点, 模型)。持久化为月度 JSON 文件 stats-yyyy-MM.json。
 */
public class TokenStatsStore {
    /** (day, ownerUuid, siteId, model) → 聚合行 */
    private final ConcurrentHashMap<RowKey, TokenUsageRecord> rows = new ConcurrentHashMap<>();
    /** 有未落盘数据的月份（monthKey = year * 12 + month - 1） */
    private final Set<Integer> dirtyMonths = ConcurrentHashMap.newKeySet();
    /** 加载失败的月份（monthKey 口径同上），由 stateLock 保护；这些月份禁止落盘覆盖原文件 */
    private final Set<Integer> blockedMonths = new HashSet<>();
    /** 统计目录整体加载失败（无法枚举已有文件）标记，由 stateLock 保护；为 true 时禁止该目录全部落盘 */
    private boolean dirLoadBlocked;
    /** 状态锁：保护「行累加 + 月份标脏」及「快照复制 + 脏标记移交」的原子性 */
    private final Object stateLock = new Object();

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Type ROW_LIST_TYPE = new TypeToken<List<TokenUsageRecord>>() {
    }.getType();
    private static final Pattern FILE_PATTERN = Pattern.compile("stats-(\\d{4})-(\\d{2})\\.json");
    private static final Logger LOGGER = LoggerFactory.getLogger(TokenStatsStore.class);

    private record RowKey(int day, String ownerUuid, String siteId, String model) {
    }

    // ---------- 查询结果模型 ----------

    /** 玩家汇总（四类 token 总和） */
    public record PlayerSummary(String uuid, String name, long input, long output,
                                long cacheRead, long cacheWrite, long requests) {
        public long total() {
            return input + output + cacheRead + cacheWrite;
        }

        /** 缓存命中率 = 缓存命中 / prompt（prompt = 输入 + 缓存命中） */
        public double cacheHitRate() {
            long prompt = input + cacheRead;
            return prompt == 0 ? 0 : (double) cacheRead / prompt;
        }
    }

    /** 双币种成本；anyXxxPrice=false 表示没有任何模型配置过该币种价格，成本值无意义 */
    public record CostResult(double cny, double usd, boolean anyCnyPrice, boolean anyUsdPrice) {
    }

    /** 玩家明细 = 汇总 + 成本 */
    public record PlayerDetail(PlayerSummary summary, CostResult cost) {
    }

    /** 一个时间桶的服务器总消耗 */
    public record BucketTotals(int startDay, int endDay, GranularityUtil.BucketUnit unit,
                               long input, long output, long cacheRead, long cacheWrite,
                               double costCny, double costUsd, boolean anyCnyPrice, boolean anyUsdPrice) {
        public long total() {
            return input + output + cacheRead + cacheWrite;
        }
    }

    // ---------- 记录 ----------

    /**
     * 记录一次 LLM 请求的 token 用量（线程安全，可在回调线程直接调用）。
     *
     * @param epochMs 请求完成时刻（毫秒）
     */
    public void record(String ownerUuid, String ownerName, String siteId, String model,
                       long inputTokens, long outputTokens, long cacheReadTokens, long cacheWriteTokens,
                       long epochMs) {
        int day = (int) LocalDate.ofInstant(java.time.Instant.ofEpochMilli(epochMs), ZoneId.systemDefault()).toEpochDay();
        RowKey key = new RowKey(day, ownerUuid, siteId, model);
        synchronized (stateLock) {
            rows.compute(key, (k, row) -> {
                TokenUsageRecord r = row != null ? row : new TokenUsageRecord(day, ownerUuid, ownerName, siteId, model);
                // 玩家名以最近一次非空为准（处理改名）
                if (ownerName != null && !ownerName.isBlank()) {
                    r.ownerName = ownerName;
                }
                r.add(inputTokens, outputTokens, cacheReadTokens, cacheWriteTokens);
                return r;
            });
            dirtyMonths.add(monthKey(day));
        }
    }

    // ---------- 查询 ----------

    /** 玩家排行（按总 token 降序） */
    public List<PlayerSummary> playerRanking() {
        Map<String, Agg> byPlayer = new HashMap<>();
        for (TokenUsageRecord row : rows.values()) {
            Agg agg = byPlayer.computeIfAbsent(row.ownerUuid, k -> new Agg(row.ownerUuid, row.ownerName));
            agg.name = row.ownerName != null && !row.ownerName.isBlank() ? row.ownerName : agg.name;
            agg.add(row);
        }
        List<PlayerSummary> list = new ArrayList<>();
        for (Agg agg : byPlayer.values()) {
            // 显示名缺失（如磁盘数据 ownerName 为 null）时回退为 uuid，避免网络编码 NPE
            if (agg.name == null) {
                agg.name = agg.uuid;
            }
            list.add(agg.toSummary());
        }
        list.sort(Comparator.comparingLong(PlayerSummary::total).reversed());
        return list;
    }

    /** 单玩家明细（含按查询时现价计算的成本） */
    public PlayerDetail playerDetail(String ownerUuid, PriceTable prices) {
        Agg agg = new Agg(ownerUuid, ownerUuid);
        List<TokenUsageRecord> playerRows = new ArrayList<>();
        for (TokenUsageRecord row : rows.values()) {
            if (row.ownerUuid.equals(ownerUuid)) {
                agg.name = row.ownerName != null && !row.ownerName.isBlank() ? row.ownerName : agg.name;
                agg.add(row);
                playerRows.add(row);
            }
        }
        return new PlayerDetail(agg.toSummary(), costOf(playerRows, prices));
    }

    /** 已知玩家：uuid → 显示名 */
    public Map<String, String> knownPlayers() {
        Map<String, String> players = new HashMap<>();
        for (TokenUsageRecord row : rows.values()) {
            players.merge(row.ownerUuid, row.ownerName, (oldName, newName) ->
                    newName == null || newName.isBlank() ? oldName : newName);
        }
        return players;
    }

    /**
     * 某玩家 ID（原始字符串，通常为 UUID；兼容历史坏 ID）是否已有统计行。
     * 按行键中的原始字符串精确匹配，不解析 UUID。
     */
    public boolean containsPlayer(String ownerId) {
        if (ownerId == null || ownerId.isEmpty()) {
            return false;
        }
        for (RowKey key : rows.keySet()) {
            if (key.ownerUuid().equals(ownerId)) {
                return true;
            }
        }
        return false;
    }

    /** 数据中最早出现的 epochDay（无数据返回 todayEpochDay） */
    public int minDay(int todayEpochDay) {
        int min = Integer.MAX_VALUE;
        for (RowKey key : rows.keySet()) {
            min = Math.min(min, key.day);
        }
        return min == Integer.MAX_VALUE ? todayEpochDay : min;
    }

    /** 按桶序列聚合服务器总消耗（含成本） */
    public List<BucketTotals> serverBuckets(List<GranularityUtil.Bucket> buckets, PriceTable prices) {
        List<BucketTotals> result = new ArrayList<>(buckets.size());
        for (GranularityUtil.Bucket bucket : buckets) {
            Agg agg = new Agg("", "");
            List<TokenUsageRecord> bucketRows = new ArrayList<>();
            for (TokenUsageRecord row : rows.values()) {
                if (bucket.contains(row.day)) {
                    agg.add(row);
                    bucketRows.add(row);
                }
            }
            CostResult cost = costOf(bucketRows, prices);
            result.add(new BucketTotals(bucket.startDay(), bucket.endDay(), bucket.unit(),
                    agg.input, agg.output, agg.cacheRead, agg.cacheWrite,
                    cost.cny(), cost.usd(), cost.anyCnyPrice(), cost.anyUsdPrice()));
        }
        return result;
    }

    /** 按 (站点, 模型) 逐行用现价累加成本；未配置价格的模型部分不计入 */
    private static CostResult costOf(List<TokenUsageRecord> rowsIn, PriceTable prices) {
        double cny = 0;
        double usd = 0;
        boolean anyCny = false;
        boolean anyUsd = false;
        for (TokenUsageRecord row : rowsIn) {
            var cnyPrice = prices.getPrice(row.siteId, row.model, PriceTable.Currency.CNY);
            if (cnyPrice.isPresent()) {
                cny += cnyPrice.get().cost(row.inputTokens, row.outputTokens, row.cacheReadTokens, row.cacheWriteTokens);
                anyCny = true;
            }
            var usdPrice = prices.getPrice(row.siteId, row.model, PriceTable.Currency.USD);
            if (usdPrice.isPresent()) {
                usd += usdPrice.get().cost(row.inputTokens, row.outputTokens, row.cacheReadTokens, row.cacheWriteTokens);
                anyUsd = true;
            }
        }
        return new CostResult(cny, usd, anyCny, anyUsd);
    }

    // ---------- 持久化 ----------

    /**
     * 从目录加载全部月度文件。
     * <p>
     * 明确确认目录或单个文件不存在时按首次运行处理；已有文件读取或解析失败时只保护该月，
     * 不进入内存、不影响其他月份加载与查询；目录整体无法枚举时保护整个目录并抛出异常。
     * 保护状态只能由后续成功的加载解除。
     */
    public void load(Path dir) {
        if (Files.notExists(dir)) {
            // 明确确认目录不存在：按首次运行发布空数据，允许后续创建目录与月度文件
            synchronized (stateLock) {
                rows.clear();
                dirtyMonths.clear();
                blockedMonths.clear();
                dirLoadBlocked = false;
            }
            return;
        }
        // 磁盘读取不放入状态锁，仅在回写内存状态时短暂持锁
        List<TokenUsageRecord> loadedRows = new ArrayList<>();
        Set<Integer> failedMonths = new HashSet<>();
        boolean dirFailed = false;
        Exception dirFailure = null;
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir, "stats-*.json")) {
            for (Path file : stream) {
                Matcher matcher = FILE_PATTERN.matcher(file.getFileName().toString());
                if (!matcher.matches()) {
                    continue;
                }
                int year = Integer.parseInt(matcher.group(1));
                int month = Integer.parseInt(matcher.group(2));
                if (month < 1 || month > 12) {
                    LOGGER.warn("统计文件名月份非法，已忽略: {}（月份 {} 不在 1-12 范围内）", file, month);
                    continue;
                }
                int monthKey = year * 12 + month - 1;
                try {
                    List<TokenUsageRecord> loaded = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), ROW_LIST_TYPE);
                    if (loaded == null) {
                        throw new IllegalStateException("内容为空或顶层为 null");
                    }
                    List<TokenUsageRecord> fileRows = new ArrayList<>();
                    for (TokenUsageRecord row : loaded) {
                        // 数组中的 null 元素不阻断后续有效行
                        if (row == null || row.ownerUuid == null || row.siteId == null || row.model == null) {
                            continue;
                        }
                        // ownerUuid 是不透明字符串：历史坏 UUID 原样保留，不解析、不修复、不因格式跳过
                        fileRows.add(row);
                    }
                    loadedRows.addAll(fileRows);
                } catch (Exception e) {
                    // 单个文件失败只保护该月并继续读取其他月份
                    failedMonths.add(monthKey);
                    LOGGER.warn("统计文件 {} 读取或解析失败，已保护原文件不再覆盖；本次运行该月新增用量仅保留在内存，"
                            + "停服后不会写入该月文件。修复原文件后重新加载可解除保护。原因: {}", file, e.toString(), e);
                }
            }
        } catch (IOException | DirectoryIteratorException e) {
            dirFailed = true;
            dirFailure = e;
        }
        synchronized (stateLock) {
            rows.clear();
            dirtyMonths.clear();
            for (TokenUsageRecord row : loadedRows) {
                rows.put(new RowKey(row.day, row.ownerUuid, row.siteId, row.model), row);
            }
            blockedMonths.clear();
            blockedMonths.addAll(failedMonths);
            dirLoadBlocked = dirFailed;
        }
        if (dirFailed) {
            throw new IllegalStateException("统计目录不可读: " + dir, dirFailure);
        }
    }

    /**
     * 落盘所有脏月份（无脏数据时为空操作）。
     * <p>
     * 每个月份独立处理：在状态锁内复制该月全部行快照并移交脏标记，释放锁后再序列化、
     * 写 .tmp、替换正式文件；写盘期间 {@link #record} 重新添加的脏标记保留到下次落盘补写。
     * 快照移交后写盘失败会在锁内重新标脏并传播原异常；尚未移交快照的失败（如建目录）
     * 不影响原脏标记。
     */
    public void flush(Path dir) throws IOException {
        List<Integer> months;
        synchronized (stateLock) {
            // 目录级加载失败时禁止向该目录写入任何统计，也不能当作首次运行
            if (dirLoadBlocked || dirtyMonths.isEmpty()) {
                return;
            }
            // 受保护月份不进入快照移交和写盘，保留其脏标记
            months = new ArrayList<>();
            for (Integer monthKey : dirtyMonths) {
                if (!blockedMonths.contains(monthKey)) {
                    months.add(monthKey);
                }
            }
        }
        // 全部脏月份均受保护时不创建目录、不写盘
        if (months.isEmpty()) {
            return;
        }
        Files.createDirectories(dir);
        for (Integer monthKey : months) {
            LocalDate monthStart = LocalDate.of(monthKey / 12, monthKey % 12 + 1, 1);
            int firstDay = (int) monthStart.toEpochDay();
            int lastDay = (int) monthStart.plusDays(monthStart.lengthOfMonth() - 1).toEpochDay();

            List<TokenUsageRecord> snapshot;
            synchronized (stateLock) {
                snapshot = new ArrayList<>();
                for (TokenUsageRecord row : rows.values()) {
                    if (row.day >= firstDay && row.day <= lastDay) {
                        snapshot.add(row.copy());
                    }
                }
                // 快照完成后移交该月的旧脏标记；此后该月的增量累加会重新标脏
                dirtyMonths.remove(monthKey);
            }
            Path file = dir.resolve("stats-%04d-%02d.json".formatted(monthStart.getYear(), monthStart.getMonthValue()));
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            try {
                Files.writeString(tmp, GSON.toJson(snapshot, ROW_LIST_TYPE), StandardCharsets.UTF_8);
                try {
                    Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException e) {
                    Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
                }
            } catch (IOException e) {
                synchronized (stateLock) {
                    dirtyMonths.add(monthKey);
                }
                throw e;
            } catch (RuntimeException e) {
                synchronized (stateLock) {
                    dirtyMonths.add(monthKey);
                }
                throw e;
            }
            // 写盘成功后不再移除标记：写盘期间重新添加的脏标记必须保留
        }
    }

    private static int monthKey(int day) {
        LocalDate date = LocalDate.ofEpochDay(day);
        return date.getYear() * 12 + date.getMonthValue() - 1;
    }

    // ---------- 内部累加器 ----------

    private static final class Agg {
        final String uuid;
        String name;
        long input;
        long output;
        long cacheRead;
        long cacheWrite;
        long requests;

        Agg(String uuid, String name) {
            this.uuid = uuid;
            this.name = name;
        }

        void add(TokenUsageRecord row) {
            input += row.inputTokens;
            output += row.outputTokens;
            cacheRead += row.cacheReadTokens;
            cacheWrite += row.cacheWriteTokens;
            requests += row.requestCount;
        }

        PlayerSummary toSummary() {
            return new PlayerSummary(uuid, name, input, output, cacheRead, cacheWrite, requests);
        }
    }
}
