package com.noctolisium.noctofabric.core.client.gui;

import com.noctolisium.noctofabric.api.mod.NoctoModManifest;
import com.noctolisium.noctofabric.core.loader.NoctoModLoader;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.ModMetadata;
import net.fabricmc.loader.api.metadata.Person;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Классический экран списка модов в стиле старого Forge для ядра NoctoFabric:
 * - Двухпанельный интерфейс: слева прокручиваемый список модов, справа полная карточка выбранного мода.
 * - Показывает как нативные моды NoctoFabricMod.json ([Nocto]), так и все Fabric-моды ([Fabric]).
 * - Фильтры: Все / Nocto / Fabric + переключатель скрытия внутренних библиотек (fabric-api-* и т.п.).
 */
public final class NoctoModsScreen extends Screen {
    private static final int BG_DIM = 0xC4080C12;
    private static final int PANEL_BG = 0xEB0F1722;
    private static final int SUBPANEL_BG = 0xD9152030;
    private static final int PANEL_BORDER = 0xFF283A4E;
    private static final int ACCENT_NOCTO = 0xFF38BDF8;
    private static final int ACCENT_FABRIC = 0xFF4ADE80;
    private static final int TEXT_MAIN = 0xFFE2E8F0;
    private static final int TEXT_SUB = 0xFF94A3B8;
    private static final int TEXT_MUTED = 0xFF64748B;
    private static final int TEXT_WARN = 0xFFFBBF24;

    private enum FilterMode {
        ALL("Все"),
        NOCTO("Nocto"),
        FABRIC("Fabric");

        final String label;
        FilterMode(String label) { this.label = label; }
    }

    private record ModEntry(
            String id,
            String name,
            String version,
            String description,
            String authors,
            String license,
            String loaderTag,
            boolean isNocto,
            boolean isLibrary,
            String apiInfo,
            String dependencies,
            String homepage,
            String fileName
    ) {}

    private final Screen parent;
    private FilterMode filterMode = FilterMode.ALL;
    private boolean showLibraries = false;
    private List<ModEntry> allMods = List.of();
    private List<ModEntry> filteredMods = List.of();
    private String selectedModId = "noctofabric";
    private int scrollOffset = 0;
    private int visibleRows = 8;
    private String statusBanner = "";

    public NoctoModsScreen(Screen parent) {
        super(Component.literal("Моды — NoctoFabric"));
        this.parent = parent;
    }

    public static void open(Screen parent) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null) {
            mc.setScreenAndShow(new NoctoModsScreen(parent));
        }
    }

    /**
     * Количество основных (небиблиотечных) модов для подписи на кнопке «Моды (N)» в OptionsScreen.
     */
    public static int countVisibleMods() {
        int count = 0;
        for (ModEntry entry : collectAllMods()) {
            if (!entry.isLibrary()) {
                count++;
            }
        }
        return count;
    }

    @Override
    protected void init() {
        clearWidgets();
        this.allMods = collectAllMods();
        rebuildFilteredList();

        int panelW = Math.min(540, this.width - 20);
        int panelX = (this.width - panelW) / 2;
        int panelTop = 10;
        int panelBottom = this.height - 10;

        // Верхняя панель фильтров
        int filterY = panelTop + 22;
        int filterW = 66;
        int gap = 4;
        int fx = panelX + 8;

        for (FilterMode mode : FilterMode.values()) {
            String label = (mode == filterMode ? "▸ " : "") + mode.label;
            addRenderableWidget(Button.builder(
                    Component.literal(label),
                    b -> {
                        this.filterMode = mode;
                        this.scrollOffset = 0;
                        this.init();
                    }
            ).bounds(fx, filterY, filterW, 18).build());
            fx += filterW + gap;
        }

        int libBtnW = Math.max(115, panelX + panelW - 8 - fx);
        addRenderableWidget(Button.builder(
                Component.literal("Ядро/Библ.: " + (showLibraries ? "Показаны" : "Скрыты")),
                b -> {
                    this.showLibraries = !this.showLibraries;
                    this.scrollOffset = 0;
                    this.init();
                }
        ).bounds(fx, filterY, libBtnW, 18).build());

        // Левая колонка: список модов
        int listX = panelX + 8;
        int listY = filterY + 24;
        int listW = Math.max(150, (int) (panelW * 0.40));
        int footerY = panelBottom - 26;
        int listBottom = footerY - 24;
        int rowH = 22;
        this.visibleRows = Math.max(3, (listBottom - listY) / rowH);

        int maxOffset = Math.max(0, filteredMods.size() - visibleRows);
        if (scrollOffset > maxOffset) scrollOffset = maxOffset;
        if (scrollOffset < 0) scrollOffset = 0;

        for (int i = 0; i < visibleRows; i++) {
            int idx = scrollOffset + i;
            if (idx >= filteredMods.size()) break;
            ModEntry entry = filteredMods.get(idx);
            boolean selected = entry.id().equals(selectedModId);
            String prefix = (selected ? "▸ " : "") + (entry.isNocto() ? "[N] " : "[F] ");
            String rawLabel = prefix + entry.name();
            String clipped = clipToWidth(rawLabel, listW - 10);

            addRenderableWidget(Button.builder(
                    Component.literal(clipped),
                    b -> {
                        this.selectedModId = entry.id();
                        this.init();
                    }
            ).bounds(listX, listY + i * rowH, listW, rowH - 2).build());
        }

        // Кнопки прокрутки списка под левой колонкой
        int scrollBtnY = footerY - 22;
        int halfListW = (listW - 4) / 2;
        Button upBtn = Button.builder(
                Component.literal("▲ Вверх"),
                b -> {
                    if (scrollOffset > 0) {
                        scrollOffset = Math.max(0, scrollOffset - 3);
                        this.init();
                    }
                }
        ).bounds(listX, scrollBtnY, halfListW, 18).build();
        upBtn.active = scrollOffset > 0;
        addRenderableWidget(upBtn);

        Button downBtn = Button.builder(
                Component.literal("▼ Вниз"),
                b -> {
                    if (scrollOffset < maxOffset) {
                        scrollOffset = Math.min(maxOffset, scrollOffset + 3);
                        this.init();
                    }
                }
        ).bounds(listX + halfListW + 4, scrollBtnY, listW - halfListW - 4, 18).build();
        downBtn.active = scrollOffset < maxOffset;
        addRenderableWidget(downBtn);

        // Нижняя панель действий
        int footerBtnW = (panelW - 16 - 12) / 3;
        addRenderableWidget(Button.builder(
                Component.literal("Настройки NoctoFabric..."),
                b -> NoctoSettingsScreen.open(this)
        ).bounds(panelX + 8, footerY, footerBtnW, 20).build());

        addRenderableWidget(Button.builder(
                Component.literal("Открыть папку mods"),
                b -> openModsFolder()
        ).bounds(panelX + 8 + footerBtnW + 6, footerY, footerBtnW, 20).build());

        addRenderableWidget(Button.builder(
                Component.literal("Готово"),
                b -> onClose()
        ).bounds(panelX + 8 + (footerBtnW + 6) * 2, footerY, footerBtnW, 20).build());
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int maxOffset = Math.max(0, filteredMods.size() - visibleRows);
        if (maxOffset > 0 && scrollY != 0) {
            int delta = scrollY > 0 ? -1 : 1;
            int next = Math.max(0, Math.min(maxOffset, scrollOffset + delta));
            if (next != scrollOffset) {
                scrollOffset = next;
                this.init();
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        g.fill(0, 0, this.width, this.height, BG_DIM);

        int panelW = Math.min(540, this.width - 20);
        int panelX = (this.width - panelW) / 2;
        int panelTop = 10;
        int panelBottom = this.height - 10;

        g.fill(panelX - 1, panelTop - 1, panelX + panelW + 1, panelBottom + 1, PANEL_BORDER);
        g.fill(panelX, panelTop, panelX + panelW, panelBottom, PANEL_BG);

        int noctoCount = 0;
        int fabricCount = 0;
        for (ModEntry m : allMods) {
            if (m.isNocto()) noctoCount++;
            else if (!m.isLibrary()) fabricCount++;
        }

        String header = "NoctoFabric Mod Loader — Nocto: " + noctoCount + " | Fabric: " + fabricCount + " | Всего: " + allMods.size();
        g.text(this.font, Component.literal(header), (this.width - this.font.width(header)) / 2, panelTop + 7, ACCENT_NOCTO, false);

        // Правая панель с подробностями выбранного мода
        int listW = Math.max(150, (int) (panelW * 0.40));
        int detailX = panelX + 8 + listW + 8;
        int detailY = panelTop + 46;
        int detailW = (panelX + panelW - 8) - detailX;
        int detailBottom = panelBottom - 32;

        g.fill(detailX - 1, detailY - 1, detailX + detailW + 1, detailBottom + 1, PANEL_BORDER);
        g.fill(detailX, detailY, detailX + detailW, detailBottom, SUBPANEL_BG);

        ModEntry selected = findSelected();
        if (selected != null) {
            int tx = detailX + 8;
            int ty = detailY + 8;
            int maxTextW = Math.max(60, detailW - 16);

            int titleColor = selected.isNocto() ? ACCENT_NOCTO : ACCENT_FABRIC;
            g.text(this.font, Component.literal(clipToWidth(selected.name(), maxTextW)), tx, ty, titleColor, false);
            ty += 12;

            String metaLine = "v" + selected.version() + "  •  " + selected.loaderTag();
            g.text(this.font, Component.literal(clipToWidth(metaLine, maxTextW)), tx, ty, TEXT_SUB, false);
            ty += 13;

            ty = drawMetaField(g, tx, ty, maxTextW, "ID: ", selected.id(), TEXT_MAIN);
            if (!selected.authors().isEmpty()) {
                ty = drawMetaField(g, tx, ty, maxTextW, "Авторы: ", selected.authors(), TEXT_MAIN);
            }
            if (!selected.license().isEmpty()) {
                ty = drawMetaField(g, tx, ty, maxTextW, "Лицензия: ", selected.license(), TEXT_SUB);
            }
            if (!selected.apiInfo().isEmpty()) {
                ty = drawMetaField(g, tx, ty, maxTextW, "Интеграция: ", selected.apiInfo(), ACCENT_NOCTO);
            }
            if (!selected.dependencies().isEmpty()) {
                ty = drawMetaField(g, tx, ty, maxTextW, "Зависимости: ", selected.dependencies(), TEXT_SUB);
            }
            if (!selected.fileName().isEmpty()) {
                ty = drawMetaField(g, tx, ty, maxTextW, "Файл: ", selected.fileName(), TEXT_MUTED);
            }

            ty += 4;
            g.fill(tx, ty, detailX + detailW - 8, ty + 1, PANEL_BORDER);
            ty += 6;

            String desc = selected.description().isBlank() ? "Описание не указано." : selected.description();
            for (String line : wrapText(desc, maxTextW)) {
                if (ty + 10 > detailBottom - 16) break;
                g.text(this.font, Component.literal(line), tx, ty, TEXT_MAIN, false);
                ty += 10;
            }

            if (!selected.homepage().isEmpty() && detailBottom - 14 > ty) {
                g.text(this.font, Component.literal(clipToWidth("Сайт: " + selected.homepage(), maxTextW)), tx, detailBottom - 13, TEXT_SUB, false);
            }
        } else {
            g.text(this.font, Component.literal("Нет модов по выбранному фильтру."), detailX + 8, detailY + 10, TEXT_SUB, false);
        }

        if (!statusBanner.isEmpty()) {
            g.text(this.font, Component.literal(statusBanner), detailX + 8, detailBottom - 13, TEXT_WARN, false);
        }

        super.extractRenderState(g);
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.setScreenAndShow(this.parent);
        }
    }

    private int drawMetaField(GuiGraphicsExtractor g, int x, int y, int maxW, String label, String value, int valueColor) {
        String combined = label + value;
        g.text(this.font, Component.literal(clipToWidth(combined, maxW)), x, y, valueColor, false);
        return y + 11;
    }

    private void rebuildFilteredList() {
        List<ModEntry> out = new ArrayList<>();
        for (ModEntry m : allMods) {
            if (!showLibraries && m.isLibrary()) continue;
            if (filterMode == FilterMode.NOCTO && !m.isNocto()) continue;
            if (filterMode == FilterMode.FABRIC && m.isNocto()) continue;
            out.add(m);
        }
        this.filteredMods = out;
        if (findSelected() == null && !filteredMods.isEmpty()) {
            this.selectedModId = filteredMods.getFirst().id();
        }
    }

    private ModEntry findSelected() {
        for (ModEntry m : filteredMods) {
            if (m.id().equals(selectedModId)) return m;
        }
        return null;
    }

    private void openModsFolder() {
        try {
            Path modsDir = FabricLoader.getInstance().getGameDir().resolve("mods").toAbsolutePath();
            String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
            if (os.contains("win")) {
                new ProcessBuilder("explorer.exe", modsDir.toString()).start();
            } else if (os.contains("mac")) {
                new ProcessBuilder("open", modsDir.toString()).start();
            } else {
                new ProcessBuilder("xdg-open", modsDir.toString()).start();
            }
            this.statusBanner = "Открыта папка: " + modsDir.getFileName();
        } catch (Exception e) {
            this.statusBanner = "Не удалось открыть папку mods: " + e.getMessage();
        }
    }

    private String clipToWidth(String text, int maxW) {
        if (text == null) return "";
        if (this.font.width(text) <= maxW) return text;
        String ellipsis = "...";
        int target = Math.max(8, maxW - this.font.width(ellipsis));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            sb.append(text.charAt(i));
            if (this.font.width(sb.toString()) > target) {
                sb.setLength(Math.max(0, sb.length() - 1));
                break;
            }
        }
        return sb + ellipsis;
    }

    private List<String> wrapText(String text, int maxW) {
        List<String> lines = new ArrayList<>();
        if (text == null || text.isBlank()) return lines;
        for (String paragraph : text.split("\n")) {
            String[] words = paragraph.trim().split("\\s+");
            StringBuilder current = new StringBuilder();
            for (String word : words) {
                if (word.isEmpty()) continue;
                String candidate = current.isEmpty() ? word : current + " " + word;
                if (this.font.width(candidate) <= maxW) {
                    current.setLength(0);
                    current.append(candidate);
                } else {
                    if (!current.isEmpty()) {
                        lines.add(current.toString());
                    }
                    current.setLength(0);
                    current.append(word);
                }
            }
            if (!current.isEmpty()) {
                lines.add(current.toString());
            }
        }
        return lines;
    }

    private static List<ModEntry> collectAllMods() {
        Map<String, ModEntry> byId = new LinkedHashMap<>();

        // 1. Нативные моды NoctoFabricMod.json (приоритет отображения)
        for (NoctoModManifest m : NoctoModLoader.loadedMods().values()) {
            String authors = m.authors() != null ? String.join(", ", m.authors()) : "";
            String deps = m.depends() != null && !m.depends().isEmpty()
                    ? m.depends().entrySet().stream()
                    .map(e -> e.getKey() + " (" + e.getValue() + ")")
                    .collect(Collectors.joining(", "))
                    : "";
            List<String> apiParts = new ArrayList<>();
            if (m.noctoApi() != null && !m.noctoApi().isBlank()) apiParts.add("API " + m.noctoApi());
            if (m.mixins() != null && !m.mixins().isEmpty()) apiParts.add("Mixins: " + m.mixins().size());
            if (m.accessWidener() != null && !m.accessWidener().isBlank()) apiParts.add("AW");

            String fileName = m.sourcePath() != null && m.sourcePath().getFileName() != null
                    ? m.sourcePath().getFileName().toString()
                    : "";

            boolean isCoreSystem = isCoreOrSystemId(m.id());
            byId.put(m.id(), new ModEntry(
                    m.id(),
                    m.name() != null && !m.name().isBlank() ? m.name() : m.id(),
                    m.version() != null ? m.version() : "0.1.0",
                    m.description() != null ? m.description() : "",
                    authors,
                    m.license() != null ? m.license() : "",
                    isCoreSystem ? "Ядро NoctoFabric" : "NoctoFabricMod.json",
                    true,
                    isCoreSystem,
                    String.join(" | ", apiParts),
                    deps,
                    m.homepage() != null ? m.homepage() : "",
                    fileName
            ));
        }

        // 2. Все Fabric-моды (дедупликация по ID — если мод уже загружен как Nocto, оставляем Nocto-карточку)
        for (ModContainer container : FabricLoader.getInstance().getAllMods()) {
            ModMetadata meta = container.getMetadata();
            String id = meta.getId();
            if (byId.containsKey(id)) continue;

            boolean isLib = isInternalLibrary(id, meta);
            String authors = meta.getAuthors().stream()
                    .map(Person::getName)
                    .collect(Collectors.joining(", "));
            String license = String.join(", ", meta.getLicense());
            String homepage = meta.getContact().get("homepage").orElse("");
            String deps = meta.getDependencies().stream()
                    .limit(6)
                    .map(d -> d.getModId())
                    .collect(Collectors.joining(", "));
            String fileName = "";
            try {
                var origin = container.getOrigin();
                if (origin.getKind() == net.fabricmc.loader.api.metadata.ModOrigin.Kind.PATH && !origin.getPaths().isEmpty()) {
                    Path p = origin.getPaths().getFirst();
                    if (p != null && p.getFileName() != null) {
                        fileName = p.getFileName().toString();
                    }
                } else if (origin.getKind() == net.fabricmc.loader.api.metadata.ModOrigin.Kind.NESTED) {
                    fileName = "встроен в " + origin.getParentModId();
                }
            } catch (Throwable ignored) {
            }

            byId.put(id, new ModEntry(
                    id,
                    meta.getName() != null && !meta.getName().isBlank() ? meta.getName() : id,
                    meta.getVersion().getFriendlyString(),
                    meta.getDescription() != null ? meta.getDescription() : "",
                    authors,
                    license,
                    isLib ? "Fabric / Библиотека" : "Fabric Loader",
                    false,
                    isLib,
                    "",
                    deps,
                    homepage,
                    fileName
            ));
        }

        List<ModEntry> sorted = new ArrayList<>(byId.values());
        sorted.sort(Comparator
                .comparing((ModEntry e) -> !e.id().equals("noctofabric"))
                .thenComparing(e -> !e.isNocto())
                .thenComparing(ModEntry::isLibrary)
                .thenComparing(e -> e.name().toLowerCase(Locale.ROOT)));
        return sorted;
    }

    private static boolean isCoreOrSystemId(String id) {
        return id.equals("noctofabric")
                || id.equals("noctofabric-api")
                || id.equals("nocto-api")
                || id.equals("nocto-patch")
                || id.equals("nocto-loader")
                || id.equals("minecraft")
                || id.equals("java")
                || id.equals("fabricloader")
                || id.equals("mixinextras");
    }

    private static boolean isInternalLibrary(String id, ModMetadata meta) {
        if (isCoreOrSystemId(id)) {
            return true;
        }
        if (id.startsWith("fabric-") && !id.equals("fabric-api")) {
            return true;
        }
        if (id.startsWith("org_") || id.startsWith("com_") || id.startsWith("io_") || id.startsWith("net_")) {
            return true;
        }
        return meta.containsCustomValue("fabric-loom:generated");
    }
}
