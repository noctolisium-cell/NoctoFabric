package com.noctolisium.noctofabric.installer;

import javax.swing.BorderFactory;
import javax.swing.DefaultComboBoxModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Графический установщик NoctoFabric в тёмной теме.
 * Первая вкладка — Modrinth App (.mrpack и прямая установка в профиль),
 * далее — официальный лаунчер Minecraft и выделенный сервер.
 */
public final class NoctoInstallerFrame extends JFrame {
    private static final Color BG_DARK = new Color(0x16, 0x18, 0x1D);
    private static final Color BG_PANEL = new Color(0x1F, 0x23, 0x2B);
    private static final Color BG_INPUT = new Color(0x28, 0x2D, 0x37);
    private static final Color ACCENT = new Color(0x3B, 0xA5, 0x5D);
    private static final Color ACCENT_BLUE = new Color(0x4F, 0x8C, 0xFF);
    private static final Color FG_TEXT = new Color(0xE8, 0xEC, 0xF2);
    private static final Color FG_MUTED = new Color(0x9A, 0xA4, 0xB2);

    private final InstallerMeta.BundledDefaults defs = InstallerMeta.defaults();

    private final DefaultComboBoxModel<String> mcVersionModel = new DefaultComboBoxModel<>();
    private final DefaultComboBoxModel<String> loaderVersionModel = new DefaultComboBoxModel<>();

    private final JComboBox<String> modrinthMcBox = new JComboBox<>(mcVersionModel);
    private final JComboBox<String> modrinthLoaderBox = new JComboBox<>(loaderVersionModel);
    private final JTextField modrinthProfilesDirField = new JTextField(InstallerMeta.defaultModrinthProfilesDir().toString());
    private final DefaultComboBoxModel<String> modrinthProfileModel = new DefaultComboBoxModel<>();
    private final JComboBox<String> modrinthProfileBox = new JComboBox<>(modrinthProfileModel);
    private final JCheckBox modrinthFabricApiCheck = new JCheckBox("Включить Fabric API (опционально, для сторонних Fabric-модов)", false);

    private final JComboBox<String> clientMcBox = new JComboBox<>(mcVersionModel);
    private final JComboBox<String> clientLoaderBox = new JComboBox<>(loaderVersionModel);
    private final JTextField clientDirField = new JTextField(InstallerMeta.defaultMinecraftDir().toString());
    private final JCheckBox clientProfileCheck = new JCheckBox("Создать профиль в launcher_profiles.json", true);
    private final JCheckBox clientCoreCheck = new JCheckBox("Установить NoctoFabric-core в mods/", true);
    private final JCheckBox clientFabricApiCheck = new JCheckBox("Скачать Fabric API (опционально, для сторонних Fabric-модов)", false);

    private final JComboBox<String> serverMcBox = new JComboBox<>(mcVersionModel);
    private final JComboBox<String> serverLoaderBox = new JComboBox<>(loaderVersionModel);
    private final JTextField serverDirField = new JTextField(Path.of("nocto-server").toAbsolutePath().toString());
    private final JCheckBox serverLauncherCheck = new JCheckBox("Скачать fabric-server-launch.jar", true);
    private final JCheckBox serverCoreCheck = new JCheckBox("Установить core + nocto-agent + nocto-bootstrap", true);
    private final JCheckBox serverFabricApiCheck = new JCheckBox("Скачать Fabric API (опционально, для сторонних Fabric-модов)", false);
    private final JCheckBox serverScriptsCheck = new JCheckBox("Создать start-server.bat и start-server.sh", true);

    private final JCheckBox showSnapshotsCheck = new JCheckBox("Снапшоты", false);
    private final JTextArea logArea = new JTextArea(8, 60);
    private final JLabel statusLabel = new JLabel("Готово к установке");

    private final List<JButton> actionButtons = new ArrayList<>();

    public NoctoInstallerFrame() {
        super("NoctoFabric Installer " + InstallerMeta.defaults().coreVersion());
        applyDarkDefaults();

        mcVersionModel.addElement(defs.minecraftVersion());
        loaderVersionModel.addElement(defs.fabricLoaderVersion());

        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(720, 560));
        setLayout(new BorderLayout(0, 8));
        getContentPane().setBackground(BG_DARK);

        add(buildHeader(), BorderLayout.NORTH);
        add(buildTabs(), BorderLayout.CENTER);
        add(buildLogPanel(), BorderLayout.SOUTH);

        refreshModrinthProfiles();
        loadRemoteVersionsAsync(false);

        pack();
        setLocationRelativeTo(null);
    }

    private void applyDarkDefaults() {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {
        }
    }

    private JPanel buildHeader() {
        JPanel header = new JPanel(new BorderLayout(8, 4));
        header.setBackground(BG_PANEL);
        header.setBorder(new EmptyBorder(12, 16, 12, 16));

        JLabel title = new JLabel("NoctoFabric Installer — Noctolisium Team");
        title.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 18));
        title.setForeground(FG_TEXT);

        JLabel sub = new JLabel("Ядро " + defs.coreVersion()
                + "  •  MC " + defs.minecraftVersion()
                + "  •  NoctoFabric Loader " + defs.fabricLoaderVersion()
                + "  •  Java 25 FFM");
        sub.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        sub.setForeground(FG_MUTED);

        JPanel left = new JPanel(new BorderLayout(0, 2));
        left.setOpaque(false);
        left.add(title, BorderLayout.NORTH);
        left.add(sub, BorderLayout.SOUTH);

        showSnapshotsCheck.setOpaque(false);
        showSnapshotsCheck.setForeground(FG_MUTED);
        showSnapshotsCheck.addActionListener(_ -> loadRemoteVersionsAsync(showSnapshotsCheck.isSelected()));

        header.add(left, BorderLayout.WEST);
        header.add(showSnapshotsCheck, BorderLayout.EAST);
        return header;
    }

    private JTabbedPane buildTabs() {
        JTabbedPane tabs = new JTabbedPane();
        tabs.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 13));
        tabs.addTab("Modrinth App", buildModrinthTab());
        tabs.addTab("Клиент (Launcher)", buildClientTab());
        tabs.addTab("Сервер", buildServerTab());
        return tabs;
    }

    private JPanel buildModrinthTab() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBackground(BG_PANEL);
        panel.setBorder(new EmptyBorder(14, 16, 14, 16));

        GridBagConstraints g = baseGbc();
        int row = 0;

        addRow(panel, g, row++, "Версия Minecraft:", modrinthMcBox);
        addRow(panel, g, row++, "NoctoFabric Loader:", modrinthLoaderBox);

        JButton browseProfilesBtn = makeSecondaryButton("Обзор...");
        browseProfilesBtn.addActionListener(_ -> chooseDir(modrinthProfilesDirField, this::refreshModrinthProfiles));
        addPathRow(panel, g, row++, "Папка профилей Modrinth:", modrinthProfilesDirField, browseProfilesBtn);

        JButton refreshBtn = makeSecondaryButton("Обновить");
        refreshBtn.addActionListener(_ -> refreshModrinthProfiles());
        addPathRow(panel, g, row++, "Существующий профиль:", modrinthProfileBox, refreshBtn);

        styleCheck(modrinthFabricApiCheck);
        g.gridx = 1;
        g.gridy = row++;
        g.gridwidth = 2;
        panel.add(modrinthFabricApiCheck, g);

        JPanel btnBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 4));
        btnBar.setOpaque(false);

        JButton exportMrpackBtn = makePrimaryButton("Создать .mrpack для Modrinth", ACCENT);
        exportMrpackBtn.addActionListener(_ -> runExportMrpack());
        actionButtons.add(exportMrpackBtn);

        JButton installProfileBtn = makePrimaryButton("Установить в выбранный профиль", ACCENT_BLUE);
        installProfileBtn.addActionListener(_ -> runInstallModrinthProfile());
        actionButtons.add(installProfileBtn);

        btnBar.add(exportMrpackBtn);
        btnBar.add(installProfileBtn);

        g.gridx = 0;
        g.gridy = row;
        g.gridwidth = 3;
        g.insets = new Insets(12, 4, 4, 4);
        panel.add(btnBar, g);
        return panel;
    }

    private JPanel buildClientTab() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBackground(BG_PANEL);
        panel.setBorder(new EmptyBorder(14, 16, 14, 16));

        GridBagConstraints g = baseGbc();
        int row = 0;

        addRow(panel, g, row++, "Версия Minecraft:", clientMcBox);
        addRow(panel, g, row++, "NoctoFabric Loader:", clientLoaderBox);

        JButton browseBtn = makeSecondaryButton("Обзор...");
        browseBtn.addActionListener(_ -> chooseDir(clientDirField, null));
        addPathRow(panel, g, row++, "Папка .minecraft:", clientDirField, browseBtn);

        styleCheck(clientProfileCheck);
        styleCheck(clientCoreCheck);
        styleCheck(clientFabricApiCheck);

        g.gridx = 1;
        g.gridwidth = 2;
        g.gridy = row++;
        panel.add(clientProfileCheck, g);
        g.gridy = row++;
        panel.add(clientCoreCheck, g);
        g.gridy = row++;
        panel.add(clientFabricApiCheck, g);

        JButton installBtn = makePrimaryButton("Установить клиент NoctoFabric", ACCENT_BLUE);
        installBtn.addActionListener(_ -> runInstallClient());
        actionButtons.add(installBtn);

        g.gridx = 1;
        g.gridy = row;
        g.gridwidth = 2;
        g.insets = new Insets(12, 4, 4, 4);
        panel.add(installBtn, g);
        return panel;
    }

    private JPanel buildServerTab() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBackground(BG_PANEL);
        panel.setBorder(new EmptyBorder(14, 16, 14, 16));

        GridBagConstraints g = baseGbc();
        int row = 0;

        addRow(panel, g, row++, "Версия Minecraft:", serverMcBox);
        addRow(panel, g, row++, "NoctoFabric Loader:", serverLoaderBox);

        JButton browseBtn = makeSecondaryButton("Обзор...");
        browseBtn.addActionListener(_ -> chooseDir(serverDirField, null));
        addPathRow(panel, g, row++, "Папка сервера:", serverDirField, browseBtn);

        styleCheck(serverLauncherCheck);
        styleCheck(serverCoreCheck);
        styleCheck(serverFabricApiCheck);
        styleCheck(serverScriptsCheck);

        g.gridx = 1;
        g.gridwidth = 2;
        g.gridy = row++;
        panel.add(serverLauncherCheck, g);
        g.gridy = row++;
        panel.add(serverCoreCheck, g);
        g.gridy = row++;
        panel.add(serverFabricApiCheck, g);
        g.gridy = row++;
        panel.add(serverScriptsCheck, g);

        JButton installBtn = makePrimaryButton("Установить сервер NoctoFabric", ACCENT_BLUE);
        installBtn.addActionListener(_ -> runInstallServer());
        actionButtons.add(installBtn);

        g.gridx = 1;
        g.gridy = row;
        g.gridwidth = 2;
        g.insets = new Insets(12, 4, 4, 4);
        panel.add(installBtn, g);
        return panel;
    }

    private JPanel buildLogPanel() {
        JPanel wrap = new JPanel(new BorderLayout(0, 6));
        wrap.setBackground(BG_DARK);
        wrap.setBorder(new EmptyBorder(6, 12, 10, 12));

        statusLabel.setForeground(FG_MUTED);
        statusLabel.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        wrap.add(statusLabel, BorderLayout.NORTH);

        logArea.setEditable(false);
        logArea.setBackground(BG_INPUT);
        logArea.setForeground(FG_TEXT);
        logArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        logArea.setLineWrap(true);
        logArea.setWrapStyleWord(true);
        JScrollPane scroll = new JScrollPane(logArea);
        scroll.setBorder(BorderFactory.createLineBorder(new Color(0x36, 0x3C, 0x48)));
        wrap.add(scroll, BorderLayout.CENTER);
        return wrap;
    }

    private void refreshModrinthProfiles() {
        Path dir = Path.of(modrinthProfilesDirField.getText().trim());
        List<String> profiles = ModrinthInstaller.listProfiles(dir);
        modrinthProfileModel.removeAllElements();
        if (profiles.isEmpty()) {
            modrinthProfileModel.addElement("(профили не найдены — используй .mrpack)");
        } else {
            for (String p : profiles) {
                modrinthProfileModel.addElement(p);
            }
        }
    }

    private void loadRemoteVersionsAsync(boolean includeSnapshots) {
        statusLabel.setText("Загрузка списков версий Fabric Meta...");
        new SwingWorker<Void, Void>() {
            private List<String> mcs = List.of();
            private List<String> loaders = List.of();

            @Override
            protected Void doInBackground() {
                try {
                    mcs = InstallerMeta.fetchMinecraftVersions(includeSnapshots);
                } catch (Exception e) {
                    appendLog("[Meta] Не удалось загрузить версии MC (" + e.getMessage() + "), оставляю " + defs.minecraftVersion());
                }
                try {
                    loaders = InstallerMeta.fetchLoaderVersions();
                } catch (Exception e) {
                    appendLog("[Meta] Не удалось загрузить версии Loader (" + e.getMessage() + "), оставляю " + defs.fabricLoaderVersion());
                }
                return null;
            }

            @Override
            protected void done() {
                if (!mcs.isEmpty()) {
                    mcVersionModel.removeAllElements();
                    if (!mcs.contains(defs.minecraftVersion())) {
                        mcVersionModel.addElement(defs.minecraftVersion());
                    }
                    for (String v : mcs) {
                        mcVersionModel.addElement(v);
                    }
                    mcVersionModel.setSelectedItem(defs.minecraftVersion());
                }
                if (!loaders.isEmpty()) {
                    loaderVersionModel.removeAllElements();
                    if (!loaders.contains(defs.fabricLoaderVersion())) {
                        loaderVersionModel.addElement(defs.fabricLoaderVersion());
                    }
                    for (String v : loaders) {
                        loaderVersionModel.addElement(v);
                    }
                    loaderVersionModel.setSelectedItem(defs.fabricLoaderVersion());
                }
                statusLabel.setText("Готово к установке");
            }
        }.execute();
    }

    private void runExportMrpack() {
        String mc = selectedString(modrinthMcBox, defs.minecraftVersion());
        String loader = selectedString(modrinthLoaderBox, defs.fabricLoaderVersion());
        boolean includeApi = modrinthFabricApiCheck.isSelected();

        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Сохранить NoctoFabric .mrpack");
        chooser.setSelectedFile(Path.of("NoctoFabric-" + defs.coreVersion() + "-mc" + mc + ".mrpack").toFile());
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        Path outFile = chooser.getSelectedFile().toPath();
        if (!outFile.getFileName().toString().toLowerCase().endsWith(".mrpack")) {
            outFile = outFile.resolveSibling(outFile.getFileName() + ".mrpack");
        }
        Path finalOut = outFile;

        runTask("Экспорт .mrpack...", () -> {
            ModrinthInstaller.exportMrpack(finalOut, mc, loader, includeApi, this::appendLog);
            SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(
                    this,
                    "Файл .mrpack создан:\n" + finalOut.toAbsolutePath()
                            + "\n\nВ Modrinth App: Create new instance -> From file -> выбери этот файл.",
                    "Modrinth .mrpack готов",
                    JOptionPane.INFORMATION_MESSAGE
            ));
        });
    }

    private void runInstallModrinthProfile() {
        String selected = selectedString(modrinthProfileBox, "");
        if (selected.isBlank() || selected.startsWith("(профили не найдены")) {
            JOptionPane.showMessageDialog(
                    this,
                    "Сначала создай профиль Fabric " + defs.minecraftVersion() + " в Modrinth App или нажми «Создать .mrpack».",
                    "Профиль не выбран",
                    JOptionPane.WARNING_MESSAGE
            );
            return;
        }
        Path profileDir = Path.of(modrinthProfilesDirField.getText().trim()).resolve(selected);
        String mc = selectedString(modrinthMcBox, defs.minecraftVersion());
        boolean includeApi = modrinthFabricApiCheck.isSelected();

        runTask("Установка в профиль Modrinth...", () -> {
            ModrinthInstaller.installIntoProfile(profileDir, mc, includeApi, this::appendLog);
            SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(
                    this,
                    "NoctoFabric установлен в профиль Modrinth:\n" + selected,
                    "Установка завершена",
                    JOptionPane.INFORMATION_MESSAGE
            ));
        });
    }

    private void runInstallClient() {
        Path mcDir = Path.of(clientDirField.getText().trim());
        String mc = selectedString(clientMcBox, defs.minecraftVersion());
        String loader = selectedString(clientLoaderBox, defs.fabricLoaderVersion());
        boolean profile = clientProfileCheck.isSelected();
        boolean core = clientCoreCheck.isSelected();
        boolean api = clientFabricApiCheck.isSelected();

        runTask("Установка клиента...", () -> {
            ClientInstaller.install(mcDir, mc, loader, profile, core, api, this::appendLog);
            SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(
                    this,
                    "Клиент NoctoFabric " + mc + " успешно установлен!",
                    "Готово",
                    JOptionPane.INFORMATION_MESSAGE
            ));
        });
    }

    private void runInstallServer() {
        Path srvDir = Path.of(serverDirField.getText().trim());
        String mc = selectedString(serverMcBox, defs.minecraftVersion());
        String loader = selectedString(serverLoaderBox, defs.fabricLoaderVersion());
        boolean launcher = serverLauncherCheck.isSelected();
        boolean core = serverCoreCheck.isSelected();
        boolean api = serverFabricApiCheck.isSelected();
        boolean scripts = serverScriptsCheck.isSelected();

        runTask("Установка сервера...", () -> {
            ServerInstaller.install(srvDir, mc, loader, launcher, core, api, scripts, this::appendLog);
            SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(
                    this,
                    "Сервер NoctoFabric установлен в:\n" + srvDir.toAbsolutePath(),
                    "Готово",
                    JOptionPane.INFORMATION_MESSAGE
            ));
        });
    }

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Exception;
    }

    private void runTask(String status, ThrowingRunnable action) {
        setActionsEnabled(false);
        statusLabel.setText(status);
        new SwingWorker<Void, Void>() {
            private Exception error;

            @Override
            protected Void doInBackground() {
                try {
                    action.run();
                } catch (Exception e) {
                    error = e;
                    appendLog("[ERROR] " + e.getMessage());
                }
                return null;
            }

            @Override
            protected void done() {
                setActionsEnabled(true);
                if (error != null) {
                    statusLabel.setText("Ошибка: " + error.getMessage());
                    JOptionPane.showMessageDialog(
                            NoctoInstallerFrame.this,
                            "Ошибка установки:\n" + error.getMessage(),
                            "Ошибка",
                            JOptionPane.ERROR_MESSAGE
                    );
                } else {
                    statusLabel.setText("Готово");
                }
            }
        }.execute();
    }

    private void setActionsEnabled(boolean enabled) {
        for (JButton btn : actionButtons) {
            btn.setEnabled(enabled);
        }
    }

    private void appendLog(String line) {
        SwingUtilities.invokeLater(() -> {
            logArea.append(line + "\n");
            logArea.setCaretPosition(logArea.getDocument().getLength());
        });
    }

    private void chooseDir(JTextField field, Runnable afterSelect) {
        JFileChooser chooser = new JFileChooser(field.getText().trim());
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            field.setText(chooser.getSelectedFile().getAbsolutePath());
            if (afterSelect != null) {
                afterSelect.run();
            }
        }
    }

    private static GridBagConstraints baseGbc() {
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(5, 4, 5, 4);
        g.fill = GridBagConstraints.HORIZONTAL;
        g.anchor = GridBagConstraints.WEST;
        return g;
    }

    private static void addRow(JPanel panel, GridBagConstraints g, int row, String label, javax.swing.JComponent comp) {
        JLabel lbl = new JLabel(label);
        lbl.setForeground(FG_TEXT);
        g.gridx = 0;
        g.gridy = row;
        g.gridwidth = 1;
        g.weightx = 0;
        panel.add(lbl, g);

        g.gridx = 1;
        g.gridwidth = 2;
        g.weightx = 1;
        panel.add(comp, g);
    }

    private static void addPathRow(JPanel panel, GridBagConstraints g, int row, String label, javax.swing.JComponent comp, JButton btn) {
        JLabel lbl = new JLabel(label);
        lbl.setForeground(FG_TEXT);
        g.gridx = 0;
        g.gridy = row;
        g.gridwidth = 1;
        g.weightx = 0;
        panel.add(lbl, g);

        g.gridx = 1;
        g.gridwidth = 1;
        g.weightx = 1;
        panel.add(comp, g);

        g.gridx = 2;
        g.gridwidth = 1;
        g.weightx = 0;
        panel.add(btn, g);
    }

    private static void styleCheck(JCheckBox box) {
        box.setOpaque(false);
        box.setForeground(FG_TEXT);
    }

    private static JButton makePrimaryButton(String text, Color bg) {
        JButton btn = new JButton(text) {
            @Override
            protected void paintComponent(java.awt.Graphics g) {
                java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
                g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
                Color fill = !isEnabled() ? new Color(71, 85, 105)
                        : getModel().isPressed() ? bg.darker()
                        : getModel().isRollover() ? bg.brighter()
                        : bg;
                g2.setColor(fill);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 6, 6);
                g2.dispose();
                super.paintComponent(g);
            }
        };
        btn.setBackground(bg);
        btn.setForeground(Color.WHITE);
        btn.setFont(btn.getFont().deriveFont(java.awt.Font.BOLD));
        btn.setFocusPainted(false);
        btn.setContentAreaFilled(false);
        btn.setOpaque(false);
        btn.setBorder(new EmptyBorder(8, 16, 8, 16));
        btn.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        return btn;
    }

    private static JButton makeSecondaryButton(String text) {
        JButton btn = new JButton(text);
        btn.setFocusPainted(false);
        return btn;
    }

    private static String selectedString(JComboBox<String> box, String fallback) {
        Object sel = box.getSelectedItem();
        return sel == null ? fallback : sel.toString();
    }
}
