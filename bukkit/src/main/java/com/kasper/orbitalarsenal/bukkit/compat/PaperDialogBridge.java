package com.kasper.orbitalarsenal.bukkit.compat;

import com.kasper.orbitalarsenal.bukkit.ui.ChatUi;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/**
 * Pure-reflection bridge to the Paper 1.21.6+ Native Dialog API.
 * Returns {@code false} cleanly on Paper 1.21.4–1.21.5 or older client protocols so callers
 * fall back seamlessly to chat-based coordinate entry.
 */
public final class PaperDialogBridge {

    public static final int DIALOG_MIN_PROTOCOL = 771; // Minecraft 1.21.6+

    private static final boolean API_PRESENT;
    private static final Class<?> DIALOG_CLASS;
    private static final Class<?> DIALOG_BASE_CLASS;
    private static final Class<?> DIALOG_AFTER_ACTION_CLASS;
    private static final Class<?> DIALOG_BODY_CLASS;
    private static final Class<?> DIALOG_INPUT_CLASS;
    private static final Class<?> ACTION_BUTTON_CLASS;
    private static final Class<?> DIALOG_ACTION_CLASS;
    private static final Class<?> DIALOG_ACTION_CALLBACK_CLASS;
    private static final Class<?> DIALOG_TYPE_CLASS;
    private static final Method SHOW_DIALOG_METHOD;

    static {
        Class<?> dialogCls = findClass("io.papermc.paper.dialog.Dialog");
        Class<?> baseCls = findClass("io.papermc.paper.registry.data.dialog.DialogBase");
        Class<?> afterCls = findClass("io.papermc.paper.registry.data.dialog.DialogBase$DialogAfterAction");
        Class<?> bodyCls = findClass("io.papermc.paper.registry.data.dialog.body.DialogBody");
        Class<?> inputCls = findClass("io.papermc.paper.registry.data.dialog.input.DialogInput");
        Class<?> btnCls = findClass("io.papermc.paper.registry.data.dialog.ActionButton");
        Class<?> actCls = findClass("io.papermc.paper.registry.data.dialog.action.DialogAction");
        Class<?> cbCls = findClass("io.papermc.paper.registry.data.dialog.action.DialogActionCallback");
        Class<?> typeCls = findClass("io.papermc.paper.registry.data.dialog.type.DialogType");
        Method showMethod = null;
        if (dialogCls != null) {
            for (Method m : Player.class.getMethods()) {
                if ("showDialog".equals(m.getName()) && m.getParameterCount() == 1) {
                    showMethod = m;
                    break;
                }
            }
        }
        DIALOG_CLASS = dialogCls;
        DIALOG_BASE_CLASS = baseCls;
        DIALOG_AFTER_ACTION_CLASS = afterCls;
        DIALOG_BODY_CLASS = bodyCls;
        DIALOG_INPUT_CLASS = inputCls;
        ACTION_BUTTON_CLASS = btnCls;
        DIALOG_ACTION_CLASS = actCls;
        DIALOG_ACTION_CALLBACK_CLASS = cbCls;
        DIALOG_TYPE_CLASS = typeCls;
        SHOW_DIALOG_METHOD = showMethod;
        API_PRESENT = dialogCls != null && baseCls != null && afterCls != null
                && bodyCls != null && inputCls != null && btnCls != null
                && actCls != null && cbCls != null && typeCls != null && showMethod != null;
    }

    private PaperDialogBridge() {
    }

    public static boolean isApiAvailable() {
        return API_PRESENT;
    }

    public static boolean supportsDialogs(Player player, ProtocolVersionAdapter protocolAdapter) {
        if (!API_PRESENT || player == null) {
            return false;
        }
        int proto = protocolAdapter != null
                ? protocolAdapter.getClientProtocol(player)
                : player.getProtocolVersion();
        return proto >= DIALOG_MIN_PROTOCOL;
    }

    /**
     * Attempts to show a native two-field (X, Z) coordinate confirmation dialog.
     *
     * @return {@code true} if the native dialog was displayed, or {@code false} if unavailable (use chat fallback).
     */
    public static boolean showCoordinateDialog(
            Plugin plugin,
            Player player,
            String title,
            Component description,
            String labelX,
            String labelZ,
            int defaultX,
            int defaultZ,
            String confirmLabel,
            String confirmTooltip,
            String cancelLabel,
            BiConsumer<String, String> onConfirm,
            Runnable onCancel
    ) {
        if (!API_PRESENT || plugin == null || player == null || !player.isOnline()) {
            return false;
        }
        try {
            ClickCallback.Options clickOptions = ClickCallback.Options.builder()
                    .uses(1)
                    .lifetime(Duration.ofMinutes(3))
                    .build();

            Object inputX = buildTextInput("coord_x", Component.text(labelX, ChatUi.GOLD), String.valueOf(defaultX));
            Object inputZ = buildTextInput("coord_z", Component.text(labelZ, ChatUi.GOLD), String.valueOf(defaultZ));
            List<Object> inputs = List.of(inputX, inputZ);

            Object confirmAction = buildCustomClickAction(clickOptions, (view, audience) -> {
                if (!(audience instanceof Player p)) {
                    return;
                }
                String rawX = invokeGetText(view, "coord_x");
                String rawZ = invokeGetText(view, "coord_z");
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (onConfirm != null) {
                        onConfirm.accept(rawX, rawZ);
                    }
                });
            });

            Object cancelAction = buildCustomClickAction(clickOptions, (view, audience) -> {
                if (audience instanceof Player && onCancel != null) {
                    Bukkit.getScheduler().runTask(plugin, onCancel);
                }
            });

            Method createButton = ACTION_BUTTON_CLASS.getMethod(
                    "create", Component.class, Component.class, int.class, DIALOG_ACTION_CLASS);
            Object confirmBtn = createButton.invoke(
                    null,
                    Component.text(confirmLabel, ChatUi.MINT),
                    confirmTooltip != null ? Component.text(confirmTooltip, ChatUi.SAND) : null,
                    150,
                    confirmAction
            );
            Object cancelBtn = createButton.invoke(
                    null,
                    Component.text(cancelLabel, ChatUi.MUTED),
                    null,
                    120,
                    cancelAction
            );

            Method plainMessage = DIALOG_BODY_CLASS.getMethod("plainMessage", Component.class, int.class);
            Object bodyEntry = plainMessage.invoke(null, description, 300);

            Object closeEnum = DIALOG_AFTER_ACTION_CLASS.getMethod("valueOf", String.class).invoke(null, "CLOSE");
            Object baseBuilder = DIALOG_BASE_CLASS.getMethod("builder", Component.class)
                    .invoke(null, Component.text(title, ChatUi.GOLD));
            baseBuilder = baseBuilder.getClass().getMethod("canCloseWithEscape", boolean.class).invoke(baseBuilder, true);
            baseBuilder = baseBuilder.getClass().getMethod("pause", boolean.class).invoke(baseBuilder, false);
            baseBuilder = baseBuilder.getClass().getMethod("afterAction", DIALOG_AFTER_ACTION_CLASS).invoke(baseBuilder, closeEnum);
            baseBuilder = baseBuilder.getClass().getMethod("body", List.class).invoke(baseBuilder, List.of(bodyEntry));
            baseBuilder = baseBuilder.getClass().getMethod("inputs", List.class).invoke(baseBuilder, inputs);
            Object dialogBase = baseBuilder.getClass().getMethod("build").invoke(baseBuilder);

            Object dialogType = DIALOG_TYPE_CLASS.getMethod("confirmation", ACTION_BUTTON_CLASS, ACTION_BUTTON_CLASS)
                    .invoke(null, confirmBtn, cancelBtn);

            Consumer<Object> factoryConsumer = factory -> {
                try {
                    Object emptyBuilder = factory.getClass().getMethod("empty").invoke(factory);
                    emptyBuilder = emptyBuilder.getClass().getMethod("base", DIALOG_BASE_CLASS).invoke(emptyBuilder, dialogBase);
                    emptyBuilder.getClass().getMethod("type", DIALOG_TYPE_CLASS).invoke(emptyBuilder, dialogType);
                } catch (Throwable ex) {
                    throw new RuntimeException(ex);
                }
            };

            Object dialog = DIALOG_CLASS.getMethod("create", Consumer.class).invoke(null, factoryConsumer);
            SHOW_DIALOG_METHOD.invoke(player, dialog);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static Object buildTextInput(String key, Component label, String initial) throws Exception {
        Method textMethod = DIALOG_INPUT_CLASS.getMethod("text", String.class, Component.class);
        Object builder = textMethod.invoke(null, key, label);
        builder = builder.getClass().getMethod("width", int.class).invoke(builder, 170);
        builder = builder.getClass().getMethod("initial", String.class).invoke(builder, initial);
        builder = builder.getClass().getMethod("maxLength", int.class).invoke(builder, 16);
        return builder.getClass().getMethod("build").invoke(builder);
    }

    private static Object buildCustomClickAction(
            ClickCallback.Options options,
            BiConsumer<Object, Object> handler
    ) throws Exception {
        Object callbackProxy = Proxy.newProxyInstance(
                DIALOG_ACTION_CALLBACK_CLASS.getClassLoader(),
                new Class<?>[]{DIALOG_ACTION_CALLBACK_CLASS},
                (proxy, method, args) -> {
                    if ("accept".equals(method.getName()) && args != null && args.length == 2) {
                        handler.accept(args[0], args[1]);
                    }
                    return null;
                }
        );
        Method customClick = DIALOG_ACTION_CLASS.getMethod("customClick", DIALOG_ACTION_CALLBACK_CLASS, ClickCallback.Options.class);
        return customClick.invoke(null, callbackProxy, options);
    }

    private static String invokeGetText(Object view, String key) {
        if (view == null) {
            return null;
        }
        try {
            Object res = view.getClass().getMethod("getText", String.class).invoke(view, key);
            return res != null ? String.valueOf(res) : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Class<?> findClass(String name) {
        try {
            return Class.forName(name);
        } catch (Throwable ignored) {
            return null;
        }
    }
}
