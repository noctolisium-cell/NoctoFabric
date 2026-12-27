package com.noctolisium.noctofabric.core.client.input;

import com.mojang.blaze3d.platform.InputConstants;
import com.noctolisium.noctofabric.api.client.KeyChordBind;
import com.noctolisium.noctofabric.core.client.gui.NoctoKeyboardScreen;
import com.noctolisium.noctofabric.core.client.gui.NoctoPartyScreen;
import com.noctolisium.noctofabric.core.client.gui.NoctoSettingsScreen;
import com.noctolisium.noctofabric.core.party.NoctoPartyNet;
import com.noctolisium.noctofabricapi.networking.NoctoClientNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * Центральный клиентский реестр биндов и сочетаний клавиш (KeyChordBind) NoctoFabric.
 * - Поддерживает одиночные клавиши и сочетания с Ctrl / Shift / Alt;
 * - Умеет инспектировать все бинды на любой клавише 100% клавиатуры (как ванильные KeyMapping, так и бинды/аккорды модов);
 * - Сохраняет пользовательские привязки в config/noctofabric_keybinds.properties.
 */
public final class NoctoKeybindRegistry {
    private static final Map<String, KeyChordBind> BINDS = new LinkedHashMap<>();
    private static final Map<String, Runnable> ACTIONS = new LinkedHashMap<>();
    private static final Map<String, Boolean> PREV_DOWN = new LinkedHashMap<>();
    private static volatile boolean initialized = false;

    public record BoundEntry(
            String sourceLabel,
            String bindId,
            String displayName,
            String chordDisplay,
            boolean isChord,
            boolean isNoctoBind,
            KeyChordBind noctoBind,
            KeyMapping vanillaMapping
    ) {}

    private NoctoKeybindRegistry() {}

    public static void initDefaults() {
        if (initialized) {
            return;
        }
        initialized = true;

        register(new KeyChordBind("nocto.hero_swap_1", "Свап героя #1", "Отряд (4 героя)", InputConstants.KEY_1, KeyChordBind.MOD_ALT),
                () -> sendPartySwap(0));
        register(new KeyChordBind("nocto.hero_swap_2", "Свап героя #2", "Отряд (4 героя)", InputConstants.KEY_2, KeyChordBind.MOD_ALT),
                () -> sendPartySwap(1));
        register(new KeyChordBind("nocto.hero_swap_3", "Свап героя #3", "Отряд (4 героя)", InputConstants.KEY_3, KeyChordBind.MOD_ALT),
                () -> sendPartySwap(2));
        register(new KeyChordBind("nocto.hero_swap_4", "Свап героя #4", "Отряд (4 героя)", InputConstants.KEY_4, KeyChordBind.MOD_ALT),
                () -> sendPartySwap(3));

        register(new KeyChordBind("nocto.open_party", "Экран отряда (4 героя)", "Отряд (4 героя)", InputConstants.KEY_P, KeyChordBind.MOD_CTRL),
                () -> NoctoPartyScreen.open(Minecraft.getInstance().gui.screen()));
        register(new KeyChordBind("nocto.open_settings", "Настройки графики/апскейлера", "NoctoFabric", InputConstants.KEY_F8, 0),
                () -> NoctoSettingsScreen.open(Minecraft.getInstance().gui.screen()));
        register(new KeyChordBind("nocto.open_keyboard", "Визуальная клавиатура 100%", "NoctoFabric", InputConstants.KEY_K, KeyChordBind.MOD_CTRL),
                () -> NoctoKeyboardScreen.open(Minecraft.getInstance().gui.screen()));

        loadFromDisk();
    }

    public static void register(KeyChordBind bind, Runnable onPressed) {
        if (bind == null || bind.id() == null || bind.id().isBlank()) {
            return;
        }
        BINDS.put(bind.id(), bind);
        if (onPressed != null) {
            ACTIONS.put(bind.id(), onPressed);
        }
    }

    public static Collection<KeyChordBind> allBinds() {
        return Collections.unmodifiableCollection(BINDS.values());
    }

    public static KeyChordBind getBind(String bindId) {
        return bindId != null ? BINDS.get(bindId) : null;
    }

    public static String formatBindLabel(String bindId, String fallback) {
        KeyChordBind bind = getBind(bindId);
        if (bind == null || !bind.isBound()) {
            return fallback;
        }
        return bind.formatChord(keyDisplayName(bind.keyCode()));
    }

    public static void tickClient(Minecraft mc) {
        if (mc == null || mc.gui == null || mc.gui.screen() != null) {
            return;
        }
        int activeMods = readCurrentModifiers();

        for (KeyChordBind bind : BINDS.values()) {
            if (!bind.isBound()) {
                continue;
            }
            boolean keyDown = InputConstants.isKeyDown(bind.keyCode());
            boolean modsMatch = (bind.modifiers() == 0) ? (activeMods == 0) : ((activeMods & bind.modifiers()) == bind.modifiers());
            boolean pressedNow = keyDown && modsMatch;
            boolean wasDown = Boolean.TRUE.equals(PREV_DOWN.get(bind.id()));
            PREV_DOWN.put(bind.id(), pressedNow);

            if (pressedNow && !wasDown) {
                Runnable action = ACTIONS.get(bind.id());
                if (action != null) {
                    action.run();
                }
            }
        }
    }

    public static int readCurrentModifiers() {
        int mods = 0;
        if (InputConstants.isKeyDown(InputConstants.KEY_LSHIFT)
                || InputConstants.isKeyDown(InputConstants.KEY_RSHIFT)) {
            mods |= KeyChordBind.MOD_SHIFT;
        }
        if (InputConstants.isKeyDown(InputConstants.KEY_LCONTROL)
                || InputConstants.isKeyDown(InputConstants.KEY_RCONTROL)) {
            mods |= KeyChordBind.MOD_CTRL;
        }
        if (InputConstants.isKeyDown(InputConstants.KEY_LALT)
                || InputConstants.isKeyDown(InputConstants.KEY_RALT)) {
            mods |= KeyChordBind.MOD_ALT;
        }
        return mods;
    }

    /**
     * Возвращает ВСЕ привязки, связанные с конкретной клавишей GLFW:
     * 1) Обычные бинды NoctoFabric;
     * 2) Сочетания клавиш (Ctrl/Shift/Alt + клавиша), где эта клавиша — основная или модификатор;
     * 3) Все ванильные и модовые KeyMapping из Minecraft.options.keyMappings.
     */
    public static List<BoundEntry> findAllBindingsForKey(int keyCode) {
        List<BoundEntry> result = new ArrayList<>();

        for (KeyChordBind bind : BINDS.values()) {
            if (bind.isBound() && bindInvolvesKey(bind, keyCode)) {
                String label = bind.formatChord(keyDisplayName(bind.keyCode()));
                result.add(new BoundEntry(
                        bind.isChord() ? "Комбинация" : "NoctoFabric",
                        bind.id(),
                        bind.displayName(),
                        label,
                        bind.isChord(),
                        true,
                        bind,
                        null
                ));
            }
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.options != null && mc.options.keyMappings != null) {
            for (KeyMapping km : mc.options.keyMappings) {
                InputConstants.Key boundKey = InputConstants.getKey(km.saveString());
                if (boundKey != null && boundKey.getType() == InputConstants.Type.KEYBOARD && boundKey.getValue() == keyCode) {
                    result.add(new BoundEntry(
                            "Minecraft",
                            km.getName(),
                            km.getName(),
                            keyDisplayName(keyCode),
                            false,
                            false,
                            null,
                            km
                    ));
                }
            }
        }

        return result;
    }

    private static boolean bindInvolvesKey(KeyChordBind bind, int keyCode) {
        if (bind.keyCode() == keyCode) {
            return true;
        }
        int mods = bind.modifiers();
        if ((mods & KeyChordBind.MOD_SHIFT) != 0 && (keyCode == InputConstants.KEY_LSHIFT || keyCode == InputConstants.KEY_RSHIFT)) {
            return true;
        }
        if ((mods & KeyChordBind.MOD_CTRL) != 0 && (keyCode == InputConstants.KEY_LCONTROL || keyCode == InputConstants.KEY_RCONTROL)) {
            return true;
        }
        if ((mods & KeyChordBind.MOD_ALT) != 0 && (keyCode == InputConstants.KEY_LALT || keyCode == InputConstants.KEY_RALT)) {
            return true;
        }
        return false;
    }

    public static String keyDisplayName(int keyCode) {
        if (keyCode <= 0) {
            return "—";
        }
        InputConstants.Key k = InputConstants.Type.KEYBOARD.getOrCreate(keyCode);
        return k.getDisplayName().getString();
    }

    public static void resetAllToDefaults() {
        for (KeyChordBind bind : BINDS.values()) {
            bind.resetToDefault();
        }
    }

    public static boolean saveToDisk() {
        Path path = configPath();
        Properties props = new Properties();
        for (KeyChordBind bind : BINDS.values()) {
            props.setProperty(bind.id(), bind.keyCode() + ":" + bind.modifiers());
        }
        try {
            Files.createDirectories(path.getParent());
            try (OutputStream out = Files.newOutputStream(path)) {
                props.store(out, "NoctoFabric KeyChordBinds (keyCode:modifiersMask)");
            }
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    public static void loadFromDisk() {
        Path path = configPath();
        if (!Files.exists(path)) {
            return;
        }
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(path)) {
            props.load(in);
            for (KeyChordBind bind : BINDS.values()) {
                String raw = props.getProperty(bind.id());
                if (raw != null && raw.contains(":")) {
                    String[] parts = raw.split(":");
                    int key = Integer.parseInt(parts[0].trim());
                    int mods = Integer.parseInt(parts[1].trim());
                    bind.setBinding(key, mods);
                }
            }
        } catch (Exception ignored) {
            // Используем значения по умолчанию
        }
    }

    private static Path configPath() {
        return FabricLoader.getInstance().getConfigDir().resolve("noctofabric_keybinds.properties");
    }

    private static void sendPartySwap(int slotIndex) {
        if (NoctoClientNetworking.canSend(NoctoPartyNet.PartySwapC2S.TYPE)) {
            NoctoClientNetworking.send(new NoctoPartyNet.PartySwapC2S((byte) slotIndex));
            return;
        }
        // Обходная точка для локального мира (IntegratedServer) и автономного клиента:
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) {
            return;
        }
        var integrated = mc.getSingleplayerServer();
        if (integrated != null) {
            java.util.UUID uuid = mc.player.getUUID();
            integrated.execute(() -> {
                var sp = integrated.getPlayerList().getPlayer(uuid);
                if (sp != null) {
                    com.noctolisium.noctofabric.core.party.NoctoPartyEngine.swapToSlot(sp, slotIndex);
                }
            });
            return;
        }
        // Если клиент на ванильном сервере без NoctoFabric — локальное переключение кэша отряда
        var local = com.noctolisium.noctofabric.api.client.NoctoClientState.getLocalParty();
        if (local != null && !local.getSlot(slotIndex).isEmpty()) {
            local.setActiveSlotIndex(slotIndex);
            com.noctolisium.noctofabric.api.event.NoctoEventBus.CORE.post(
                    new com.noctolisium.noctofabric.api.event.PartyEvents.PartySyncedClientEvent(local)
            );
        }
    }
}
