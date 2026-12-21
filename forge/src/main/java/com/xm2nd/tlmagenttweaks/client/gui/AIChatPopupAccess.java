package com.xm2nd.tlmagenttweaks.client.gui;

import com.github.tartaricacid.touhoulittlemaid.client.gui.entity.maid.ai.AIChatScreen;
import com.xm2nd.tlmagenttweaks.TlmAgentTweaks;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * 读取 TLM {@link AIChatScreen} 私有下拉弹窗状态（{@code openPopup}、{@code popupGeometry}、
 * {@code PopupEntry}）的只读反射缓存。
 * <p>
 * 目标字段与私有嵌套 record 均属于 TLM 自有成员，不在原版混淆重映射范围内；句柄按首次访问缓存，
 * 反射失败时静默降级返回 {@code null}，不影响 TLM 原生弹窗。
 */
@OnlyIn(Dist.CLIENT)
public final class AIChatPopupAccess {

    private static volatile boolean initialized;
    private static volatile boolean available;
    private static volatile boolean failureLogged;
    private static Field openPopupField;
    private static Field popupGeometryField;
    private static volatile boolean geomMethodsReady;
    private static Method geomX;
    private static Method geomY;
    private static Method geomWidth;
    private static Method geomVisibleCount;
    private static Method geomEntries;
    private static volatile boolean entryMethodsReady;
    private static Method entryLabel;
    private static Method entryHeader;
    private static Method entrySelected;
    private static Method entrySite;
    private static Method entryModel;

    private AIChatPopupAccess() {
    }

    public record Snapshot(int x, int y, int width, int visibleCount, List<Item> entries) {

        public int height(int rowHeight) {
            return this.visibleCount * rowHeight;
        }

        public boolean hasScrollbar() {
            return this.entries.size() > this.visibleCount;
        }

        public boolean contains(double mouseX, double mouseY, int rowHeight) {
            return this.x <= mouseX && mouseX < this.x + this.width
                    && this.y <= mouseY && mouseY < this.y + height(rowHeight);
        }
    }

    public record Item(Component label, boolean header, boolean selected, String site, String model) {
    }

    public static boolean isLlmPopupOpen(AIChatScreen screen) {
        if (!ensureInitialized()) {
            return false;
        }
        try {
            Object open = openPopupField.get(screen);
            return open instanceof Enum<?> popupType && "LLM".equals(popupType.name());
        } catch (ReflectiveOperationException e) {
            logOnce("Failed to read AIChatScreen.openPopup", e);
            return false;
        }
    }

    public static Snapshot readGeometry(AIChatScreen screen) {
        if (!ensureInitialized()) {
            return null;
        }
        try {
            Object geometry = popupGeometryField.get(screen);
            if (geometry == null) {
                return null;
            }
            if (!ensureGeometryMethods(geometry.getClass())) {
                return null;
            }
            int x = (Integer) geomX.invoke(geometry);
            int y = (Integer) geomY.invoke(geometry);
            int width = (Integer) geomWidth.invoke(geometry);
            int visibleCount = (Integer) geomVisibleCount.invoke(geometry);
            List<?> rawEntries = (List<?>) geomEntries.invoke(geometry);
            if (rawEntries == null || rawEntries.isEmpty()) {
                return new Snapshot(x, y, width, visibleCount, List.of());
            }
            if (!ensureEntryMethods(rawEntries.get(0).getClass())) {
                return null;
            }
            List<Item> items = new ArrayList<>(rawEntries.size());
            for (Object raw : rawEntries) {
                Component label = (Component) entryLabel.invoke(raw);
                boolean header = (Boolean) entryHeader.invoke(raw);
                boolean selected = (Boolean) entrySelected.invoke(raw);
                String site = (String) entrySite.invoke(raw);
                String model = (String) entryModel.invoke(raw);
                items.add(new Item(label, header, selected, site, model));
            }
            return new Snapshot(x, y, width, visibleCount, items);
        } catch (ReflectiveOperationException e) {
            logOnce("Failed to read AIChatScreen.popupGeometry", e);
            return null;
        }
    }

    private static boolean ensureInitialized() {
        if (initialized) {
            return available;
        }
        synchronized (AIChatPopupAccess.class) {
            if (initialized) {
                return available;
            }
            try {
                Field openField = AIChatScreen.class.getDeclaredField("openPopup");
                openField.setAccessible(true);
                Field geomField = AIChatScreen.class.getDeclaredField("popupGeometry");
                geomField.setAccessible(true);
                openPopupField = openField;
                popupGeometryField = geomField;
                available = true;
            } catch (ReflectiveOperationException e) {
                logOnce("Failed to initialize AIChatPopupAccess", e);
                available = false;
            } finally {
                initialized = true;
            }
            return available;
        }
    }

    private static boolean ensureGeometryMethods(Class<?> geomClass) throws NoSuchMethodException {
        if (geomMethodsReady) {
            return true;
        }
        synchronized (AIChatPopupAccess.class) {
            if (geomMethodsReady) {
                return true;
            }
            Method x = accessibleMethod(geomClass, "x");
            Method y = accessibleMethod(geomClass, "y");
            Method width = accessibleMethod(geomClass, "width");
            Method visibleCount = accessibleMethod(geomClass, "visibleCount");
            Method entries = accessibleMethod(geomClass, "entries");
            geomX = x;
            geomY = y;
            geomWidth = width;
            geomVisibleCount = visibleCount;
            geomEntries = entries;
            geomMethodsReady = true;
            return true;
        }
    }

    private static boolean ensureEntryMethods(Class<?> entryClass) throws NoSuchMethodException {
        if (entryMethodsReady) {
            return true;
        }
        synchronized (AIChatPopupAccess.class) {
            if (entryMethodsReady) {
                return true;
            }
            Method label = accessibleMethod(entryClass, "label");
            Method header = accessibleMethod(entryClass, "header");
            Method selected = accessibleMethod(entryClass, "selected");
            Method site = accessibleMethod(entryClass, "site");
            Method model = accessibleMethod(entryClass, "model");
            entryLabel = label;
            entryHeader = header;
            entrySelected = selected;
            entrySite = site;
            entryModel = model;
            entryMethodsReady = true;
            return true;
        }
    }

    private static void logOnce(String message, ReflectiveOperationException e) {
        if (!failureLogged) {
            failureLogged = true;
            TlmAgentTweaks.LOGGER.warn(message, e);
        }
    }

    private static Method accessibleMethod(Class<?> owner, String name) throws NoSuchMethodException {
        Method method = owner.getDeclaredMethod(name);
        method.setAccessible(true);
        return method;
    }
}
