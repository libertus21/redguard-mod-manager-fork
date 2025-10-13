package modManager;

import redguard.RtxDatabase;
import redguard.RtxEntry;
import redguard.Utils;

import javax.sound.sampled.*;
import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.*;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.*;
import java.util.ArrayList;
import java.util.List;

import static modManager.RedguardModManager.logger;

public class DialogueEditor {
    private static final String TITLE = "Redguard Dialogue Editor";
    private static final Color MODIFIED_COLOR = Color.GREEN;

    // GUI fields
    private JFrame window;
    private List<JTextField> subtitleFields;
    private JPanel dialogueListPanel;
    private SpringLayout dialogueListLayout;
    private JScrollPane scrollPane;
    private JPanel selectedLabelPanel;
    private JButton playStopButton;
    private JTextField searchBar;
    private JTextField filterBar;
    private JTextField experimentalFilterBar;
    private int lastFoundIndex;
    private String currentFilter;
    private String currentExperimentalFilter;

    // RTX Database
    private final RtxDatabase rtxDatabase;
    private RtxEntry selectedRtxEntry;
    private Clip currentAudioClip;

    public DialogueEditor(RtxDatabase rtxDatabase) {
        this.rtxDatabase = rtxDatabase;
        selectedRtxEntry = null;
        selectedLabelPanel = null;
        currentAudioClip = null;
        currentFilter = "";
        currentExperimentalFilter = "";
        createAndShowGUI();
    }

    private void createAndShowGUI() {
        window = new JFrame(TITLE);
        window.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        window.setMinimumSize(new Dimension(800, 600));
        if (RedguardModManager.appIconImage != null) window.setIconImage(RedguardModManager.appIconImage);
        subtitleFields = new ArrayList<>();

        // Split GUI creation into sections
        createMenuBar();
        createTextFields();
        createBottomPanel();

        packGUI();
        window.setLocationRelativeTo(null);
        window.setVisible(true);
    }

    /**
     * Create the menu bar at the top with items for various commands.
     */
    private void createMenuBar() {
        JMenuBar menuBar = new JMenuBar();
        window.setJMenuBar(menuBar);

        // File menu
        JMenu fileMenu = new JMenu("File");
        fileMenu.setMnemonic('f');
        menuBar.add(fileMenu);
        // File menu items
        ModManagerUtils.createMenuItem(fileMenu, "Save RTX...", _ -> saveRtxFile());
        fileMenu.addSeparator();
        ModManagerUtils.createMenuItem(fileMenu, "Export Selected Audio...", _ -> exportSelectedAudio());
        ModManagerUtils.createMenuItem(fileMenu, "Export All Audio...", _ -> exportAllAudio());
        fileMenu.addSeparator();
        ModManagerUtils.createMenuItem(fileMenu, "Exit Dialogue Editor", _ -> window.dispose());
    }

    /**
     * Create the list of text fields that takes up the majority of the editor window.
     */
    private void createTextFields() {
        dialogueListLayout = new SpringLayout();
        dialogueListPanel = new JPanel(dialogueListLayout);

        // Get filtered entries
        java.util.List<RtxEntry> filteredEntries = rtxDatabase.stream()
                .filter(this::matchesFilter)
                .toList();

        // Auto-sort by middle part when using experimental filter
        if (!currentExperimentalFilter.isEmpty()) {
            filteredEntries = filteredEntries.stream()
                    .sorted((entry1, entry2) -> {
                        String label1 = entry1.getLabel().toLowerCase();
                        String label2 = entry2.getLabel().toLowerCase();
                        
                        // Get the middle part (everything except first and last character)
                        String middle1 = getMiddlePart(label1);
                        String middle2 = getMiddlePart(label2);
                        
                        // First sort by middle part
                        int middleCompare = middle1.compareTo(middle2);
                        if (middleCompare != 0) {
                            return middleCompare;
                        }
                        
                        // If middle parts are the same, sort by last character (a, b, c, d...)
                        char last1 = label1.charAt(label1.length() - 1);
                        char last2 = label2.charAt(label2.length() - 1);
                        return Character.compare(last1, last2);
                    })
                    .toList();
        }

        // Create text fields for sorted entries
        filteredEntries.forEach(this::createTextField);

        scrollPane = new JScrollPane(dialogueListPanel, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scrollPane.setPreferredSize(new Dimension(800, 560));
        scrollPane.getVerticalScrollBar().setUnitIncrement(4);
        scrollPane.getVerticalScrollBar().addAdjustmentListener(_ -> lastFoundIndex = (scrollPane.getVerticalScrollBar().getValue() + 20) / 30);
        window.add(scrollPane, BorderLayout.CENTER);
    }

    /**
     * Get the middle part of a label (everything except first and last character).
     */
    private String getMiddlePart(String label) {
        if (label.length() <= 2) {
            return ""; // No middle part for labels of 2 characters or less
        }
        return label.substring(1, label.length() - 1);
    }

    private void createTextField(RtxEntry rtxEntry) {
        JTextField textField = new JTextField();

        addTextModifiedListener(textField, rtxEntry);
        if (subtitleFields.isEmpty()) {
            dialogueListLayout.putConstraint(SpringLayout.NORTH, textField, 10, SpringLayout.NORTH, dialogueListPanel);
        } else {
            dialogueListLayout.putConstraint(SpringLayout.NORTH, textField, 10, SpringLayout.SOUTH, subtitleFields.getLast());
        }
        dialogueListLayout.putConstraint(SpringLayout.WEST, textField, 45, SpringLayout.WEST, dialogueListPanel);
        dialogueListLayout.putConstraint(SpringLayout.EAST, textField, -5, SpringLayout.EAST, dialogueListPanel);
        String subtitle = rtxEntry.getSubtitle();
        if (subtitle.isEmpty()) {
            textField.setBackground(MODIFIED_COLOR);
        } else {
            textField.setText(subtitle);
            textField.setCaretPosition(0);
        }
        subtitleFields.add(textField);
        dialogueListPanel.add(textField);

        JPanel labelPanel = new JPanel();
        addLabelPanelSelectionListener(labelPanel, rtxEntry);
        labelPanel.add(new JLabel(rtxEntry.getLabel()));
        dialogueListLayout.putConstraint(SpringLayout.NORTH, labelPanel, 0, SpringLayout.NORTH, textField);
        dialogueListLayout.putConstraint(SpringLayout.WEST, labelPanel, 5, SpringLayout.WEST, dialogueListPanel);
        dialogueListPanel.add(labelPanel);
    }

    private void packGUI() {
        dialogueListPanel.setPreferredSize(new Dimension(0, 10 + rtxDatabase.size() * 30));
        window.pack();
    }

    /**
     * Add a mouse adapter to the provided panel to allow selecting dialogue labels and playing audio from them.
     *
     * @param labelPanel The panel to add this listener to
     * @param rtxEntry   The RtxEntry to associate this panel with
     */
    private void addLabelPanelSelectionListener(JPanel labelPanel, RtxEntry rtxEntry) {
        labelPanel.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseReleased(MouseEvent e) {
                if (currentAudioClip != null) {
                    currentAudioClip.stop();
                }
                if (selectedLabelPanel != null) {
                    if (selectedLabelPanel.equals(labelPanel)) {
                        playOrStopSelectedAudio();
                    } else {
                        selectedLabelPanel.setBackground(null);
                    }
                }
                selectedRtxEntry = rtxEntry;
                selectedLabelPanel = labelPanel;
                labelPanel.setBackground(Color.GRAY);
            }

            @Override
            public void mouseEntered(MouseEvent e) {
                if (!labelPanel.equals(selectedLabelPanel)) {
                    labelPanel.setBackground(Color.LIGHT_GRAY);
                }
            }

            @Override
            public void mouseExited(MouseEvent e) {
                if (!labelPanel.equals(selectedLabelPanel)) {
                    labelPanel.setBackground(null);
                }
            }
        });
    }

    /**
     * Add a key adapter to the provided panel to allow showing modified color.
     *
     * @param textField The text field to add this listener to
     * @param rtxEntry  The RtxEntry to associate this text field with
     */
    private void addTextModifiedListener(JTextField textField, RtxEntry rtxEntry) {
        textField.addKeyListener(new KeyAdapter() {
            @Override
            public void keyReleased(KeyEvent e) {
                String subtitle = rtxEntry.getSubtitle();
                if (!subtitle.isEmpty() && textField.getText().equals(subtitle)) {
                    textField.setBackground(Color.WHITE);
                } else {
                    textField.setBackground(MODIFIED_COLOR);
                }
            }
        });
    }

    /**
     * Create bottom panel that holds the find text field and load/save buttons.
     */
    private void createBottomPanel() {
        JPanel bottomPanel = new JPanel();
        bottomPanel.setPreferredSize(new Dimension(0, 40));
        window.add(bottomPanel, BorderLayout.SOUTH);

        // Play & stop audio button
        playStopButton = ModManagerUtils.createButton(bottomPanel, "▶", _ -> playOrStopSelectedAudio());
        bottomPanel.add(Box.createHorizontalStrut(25));

        // Filter bar and button for filtering by NPC name
        bottomPanel.add(new JLabel("Filtrar NPC (ej: prnell, favis, pf, pfv):"));
        filterBar = new JTextField(8);
        filterBar.addActionListener(_ -> applyFilter());
        bottomPanel.add(filterBar);
        JButton filterButton = new JButton("✓");
        filterButton.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseReleased(MouseEvent e) {
                applyFilter();
            }
        });
        bottomPanel.add(filterButton);
        JButton clearFilterButton = new JButton("✕");
        clearFilterButton.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseReleased(MouseEvent e) {
                clearFilter();
            }
        });
        bottomPanel.add(clearFilterButton);
        bottomPanel.add(Box.createHorizontalStrut(15));

        // Experimental filter bar for first letter filtering
        bottomPanel.add(new JLabel("Filtro Experimental (1ra letra):"));
        JTextField experimentalFilterBar = new JTextField(3);
        experimentalFilterBar.addActionListener(_ -> applyExperimentalFilter(experimentalFilterBar.getText()));
        bottomPanel.add(experimentalFilterBar);
        JButton experimentalFilterButton = new JButton("🔬");
        experimentalFilterButton.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseReleased(MouseEvent e) {
                applyExperimentalFilter(experimentalFilterBar.getText());
            }
        });
        bottomPanel.add(experimentalFilterButton);
        JButton clearExperimentalButton = new JButton("✕");
        clearExperimentalButton.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseReleased(MouseEvent e) {
                clearExperimentalFilter();
            }
        });
        bottomPanel.add(clearExperimentalButton);
        
        // Button to export filtered dialogues to RTX Changes file
        JButton exportFilteredButton = new JButton("📄 Exportar");
        exportFilteredButton.setToolTipText("Exporta los diálogos filtrados a un archivo RTX Changes");
        exportFilteredButton.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseReleased(MouseEvent e) {
                exportFilteredDialogues();
            }
        });
        bottomPanel.add(exportFilteredButton);
        
        // Info label for experimental filter
        JLabel infoLabel = new JLabel("(Auto-ordena)");
        infoLabel.setForeground(Color.GRAY);
        bottomPanel.add(infoLabel);
        bottomPanel.add(Box.createHorizontalStrut(15));

        // Search bar and button for finding label or subtitle matches
        bottomPanel.add(new JLabel("Buscar:"));
        searchBar = new JTextField(8);
        searchBar.addActionListener(_ -> findText());
        bottomPanel.add(searchBar);
        JButton searchButton = new JButton("\uD83D\uDD0D");
        searchButton.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseReleased(MouseEvent e) {
                findText();
            }
        });
        bottomPanel.add(searchButton);
        bottomPanel.add(Box.createHorizontalStrut(15));

        // Buttons
        ModManagerUtils.createButton(bottomPanel, "Add Entry", _ -> addRtxEntry());
        ModManagerUtils.createButton(bottomPanel, "Delete Entry", _ -> deleteSelectedRtxEntry());
        bottomPanel.add(Box.createHorizontalStrut(15));
        ModManagerUtils.createButton(bottomPanel, "Analizar NPCs", _ -> analyzeNPCs());
        bottomPanel.add(Box.createHorizontalStrut(15));
        ModManagerUtils.createButton(bottomPanel, "Save to Mod", _ -> saveToMod());
    }

    /**
     * Search for the next label or text field starting at foundIndex that matches the text in searchBar. If
     * the last text field is reached, continue from the top to make sure everything is searched.
     */
    private void findText() {
        String findText = searchBar.getText().toLowerCase();
        for (int i = 0; i < subtitleFields.size(); i++) {
            int nextIndex = (lastFoundIndex + 1 + i) % subtitleFields.size();
            JTextField foundSubtitleField = subtitleFields.get(nextIndex);
            boolean found = false;

            // Get the corresponding RtxEntry for this text field
            int fieldCount = 0;
            RtxEntry foundEntry = null;
            for (RtxEntry entry : rtxDatabase.stream().toList()) {
                if (matchesFilter(entry)) {
                    if (fieldCount == nextIndex) {
                        foundEntry = entry;
                        break;
                    }
                    fieldCount++;
                }
            }

            if (foundEntry != null) {
            // Check label
                if (foundEntry.getLabel().toLowerCase().contains(findText)) {
                found = true;
            } else {
                // Check text field
                int textPos = foundSubtitleField.getText().toLowerCase().indexOf(findText);
                if (textPos != -1) {
                    found = true;
                    // Select found text
                    foundSubtitleField.requestFocus();
                    foundSubtitleField.setCaretPosition(textPos);
                    foundSubtitleField.moveCaretPosition(textPos + findText.length());
                }
            }

            if (found) {
                // Deselect last found subtitle text
                JTextField lastFoundSubtitleField = subtitleFields.get(lastFoundIndex);
                if (lastFoundSubtitleField != null) {
                    lastFoundSubtitleField.setCaretPosition(0);
                    lastFoundSubtitleField.moveCaretPosition(0);
                }

                scrollPane.getVerticalScrollBar().setValue(subtitleFields.get(nextIndex).getY());
                lastFoundIndex = nextIndex;
                break;
                }
            }
        }
    }

    /**
     * Apply the filter by NPC name/label and refresh the dialogue list.
     */
    private void applyFilter() {
        currentFilter = filterBar.getText().trim();
        refreshDialogueList();
    }

    /**
     * Check if an RtxEntry matches the current filter criteria.
     * Supports both NPC name in subtitle text and audio code prefixes.
     */
    private boolean matchesFilter(RtxEntry entry) {
        // If no filters are active, show all entries
        if (currentFilter.isEmpty() && currentExperimentalFilter.isEmpty()) {
            return true;
        }
        
        String label = entry.getLabel().toLowerCase();
        String subtitle = entry.getSubtitle().toLowerCase();
        
        // Check experimental filter first (first letter + final letters a-z)
        if (!currentExperimentalFilter.isEmpty()) {
            return matchesExperimentalFilter(entry);
        }
        
        // Check regular filter
        if (!currentFilter.isEmpty()) {
            String filter = currentFilter.toLowerCase();
            
            // 1. Check if filter matches the audio code directly
            if (label.contains(filter)) {
                return true;
            }
            
            // 2. Check if filter matches the audio code prefix (2-3 characters)
            if (filter.length() >= 2 && label.startsWith(filter)) {
                return true;
            }
            
            // 3. Check if NPC name appears in the subtitle text
            if (subtitle.contains(filter)) {
                return true;
            }
            
            // 4. Check if this code belongs to a known NPC based on content analysis
            return isCodeForNPC(entry, filter);
        }
        
        return true;
    }

    /**
     * Check if a code belongs to a specific NPC based on content analysis.
     */
    private boolean isCodeForNPC(RtxEntry entry, String npcFilter) {
        String subtitle = entry.getSubtitle().toLowerCase();
        String label = entry.getLabel().toLowerCase();
        
        // Direct name matching
        if (subtitle.contains(npcFilter)) {
            return true;
        }
        
        // Known NPC patterns from subtitle analysis
        switch (npcFilter.toLowerCase()) {
            case "brennan":
                return subtitle.contains("brennan") || subtitle.contains("captain") ||
                       subtitle.contains("commander") || subtitle.contains("sir");
                       
            case "cyrus":
                return subtitle.contains("cyrus") || subtitle.contains("imperial") ||
                       subtitle.contains("emperor") || subtitle.contains("legion");
                       
            case "prnell":
                return subtitle.contains("prnell") || label.startsWith("p") ||
                       (label.startsWith("pf") && subtitle.contains("friend"));
                       
            case "favis":
                return subtitle.contains("favis") || subtitle.contains("bell") ||
                       subtitle.contains("ring") || subtitle.contains("nuisance");
                       
            case "gorrick":
                return subtitle.contains("gorrick") || label.startsWith("g") ||
                       (label.startsWith("gt") && subtitle.contains("torch"));
                       
            case "torch":
                return subtitle.contains("torch") || subtitle.contains("fire") ||
                       subtitle.contains("flame") || subtitle.contains("light");
                       
            case "compass":
                return subtitle.contains("compass") || subtitle.contains("direction") ||
                       subtitle.contains("north") || subtitle.contains("south");
                       
            case "feather":
                return subtitle.contains("feather") || subtitle.contains("bird") ||
                       subtitle.contains("fly") || subtitle.contains("wind");
                       
            case "iszara":
                return subtitle.contains("iszara") || subtitle.contains("league") ||
                       subtitle.contains("pirates") || subtitle.contains("sea");
                       
            case "league":
                return subtitle.contains("league") || subtitle.contains("pirates") ||
                       subtitle.contains("ship") || subtitle.contains("sail");
                       
            case "maiko":
                return subtitle.contains("maiko") || subtitle.contains("samurai") ||
                       subtitle.contains("sword") || subtitle.contains("honor");
                       
            case "guard":
            case "guards":
                return subtitle.contains("guard") || subtitle.contains("soldier") ||
                       subtitle.contains("patrol") || subtitle.contains("watch");
                       
            case "merchant":
                return subtitle.contains("merchant") || subtitle.contains("trader") ||
                       subtitle.contains("buy") || subtitle.contains("sell") ||
                       subtitle.contains("gold") || subtitle.contains("coin");
                       
            case "citizen":
                return subtitle.contains("citizen") || subtitle.contains("town") ||
                       subtitle.contains("village") || subtitle.contains("local");
                       
            case "pf":
                // PF pattern: Prnell talking about Favis
                return label.startsWith("pf") || 
                       (subtitle.contains("prnell") && subtitle.contains("favis"));
                       
            case "pfv":
                // PFV pattern: Specific conversation about Favis
                return label.startsWith("pfv") ||
                       (subtitle.contains("friend") && subtitle.contains("nuisance"));
                       
            default:
                // For any other filter, try to find it in the subtitle
                return subtitle.contains(npcFilter);
        }
    }

    /**
     * Clear the filter and show all dialogues.
     */
    private void clearFilter() {
        currentFilter = "";
        filterBar.setText("");
        currentExperimentalFilter = "";
        experimentalFilterBar.setText("");
        refreshDialogueList();
    }

    /**
     * Apply experimental filter based on first letter and final letters a-z.
     * Automatically sorts by middle part (topic).
     */
    private void applyExperimentalFilter(String firstLetter) {
        if (firstLetter.length() != 1) {
            return; // Only accept single character
        }
        
        currentFilter = ""; // Clear regular filter
        currentExperimentalFilter = firstLetter.toLowerCase();
        filterBar.setText(""); // Clear regular filter bar
        refreshDialogueList();
    }

    /**
     * Clear experimental filter.
     */
    private void clearExperimentalFilter() {
        currentExperimentalFilter = "";
        experimentalFilterBar.setText("");
        refreshDialogueList();
    }

    /**
     * Export all filtered dialogues to an RTX Changes file for translation.
     */
    private void exportFilteredDialogues() {
        // Check if there's an active filter
        if (currentExperimentalFilter.isEmpty()) {
            ModManagerUtils.showWarning(window, "Por favor, aplica un filtro experimental primero (ej: K, P, B).");
            return;
        }
        
        // Ask user to select a mod
        Mod mod = RedguardModManager.showModSelectionDialog(window, 
                "Elige un mod para exportar los diálogos filtrados.",
                "Exportar Diálogos Filtrados");
        if (mod == null) return;
        
        // Create the RTX Changes file path
        File changesFile = RedguardModManager.getModPath(mod).resolve(RedguardModManager.RTX_CHANGES).toFile();
        
        try (BufferedWriter writer = new BufferedWriter(new FileWriter(changesFile))) {
            int exportedCount = 0;
            
            // Iterate through all entries in the database
            for (int i = 0; i < rtxDatabase.size(); i++) {
                RtxEntry rtxEntry = rtxDatabase.get(i);
                
                // Check if this entry matches the current filter
                if (matchesFilter(rtxEntry)) {
                    // Write the entry in RTX Changes format: index\tlabel\tsubtitle
                    writer.write(i + "\t" + rtxEntry.getLabel() + "\t" + rtxEntry.getSubtitle());
                    writer.newLine();
                    exportedCount++;
                }
            }
            
            // Show success message
            JOptionPane.showMessageDialog(window, 
                    String.format("✅ Se exportaron %d diálogos filtrados a:\n%s\n\nAhora puedes editar el archivo y traducir los diálogos.", 
                            exportedCount, changesFile.getPath()),
                    "Exportación Exitosa", 
                    JOptionPane.INFORMATION_MESSAGE);
            
            logger.info("Exported " + exportedCount + " filtered dialogues to: " + changesFile.getPath());
            
        } catch (IOException e) {
            ModManagerUtils.showError(window, "Error al exportar diálogos: " + e.getMessage());
        }
    }

    /**
     * Check if entry matches experimental filter (first letter + final letters a-z).
     */
    private boolean matchesExperimentalFilter(RtxEntry entry) {
        String label = entry.getLabel().toLowerCase();
        
        if (label.isEmpty()) {
            return false;
        }
        
        // Check if first letter matches
        char firstChar = label.charAt(0);
        if (firstChar != currentExperimentalFilter.charAt(0)) {
            return false;
        }
        
        // Check if last character is a letter from a to z (for dialogue sequences)
        if (label.length() >= 2) {
            char lastChar = label.charAt(label.length() - 1);
            return lastChar >= 'a' && lastChar <= 'z';
        }
        
        return true; // Show entries that start with the letter even if no final letter
    }


    /**
     * Refresh the dialogue list by recreating all text fields with current filter.
     */
    private void refreshDialogueList() {
        // Save current modifications before refreshing
        for (int i = 0; i < subtitleFields.size(); i++) {
            JTextField textField = subtitleFields.get(i);
            if (textField.getBackground().equals(MODIFIED_COLOR)) {
                // Find the corresponding RtxEntry
                int fieldCount = 0;
                for (RtxEntry entry : rtxDatabase.stream().toList()) {
                    if (matchesFilter(entry)) {
                        if (fieldCount == i) {
                            entry.setSubtitle(textField.getText());
                            break;
                        }
                        fieldCount++;
                    }
                }
            }
        }

        // Clear existing fields
        subtitleFields.clear();
        dialogueListPanel.removeAll();

        // Recreate text fields with filter
        rtxDatabase.stream()
                .filter(this::matchesFilter)
                .forEach(this::createTextField);

        // Update panel size and refresh
        dialogueListPanel.setPreferredSize(new Dimension(0, 10 + subtitleFields.size() * 30));
        dialogueListPanel.revalidate();
        dialogueListPanel.repaint();
        
        // Reset selection
        selectedRtxEntry = null;
        selectedLabelPanel = null;
        lastFoundIndex = 0;
    }

    /**
     * Ask for the folder to save the RTX file, then use the public method.
     */
    private void saveRtxFile() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Save RTX");
        chooser.setSelectedFile(new File("ENGLISH"));
        int option = chooser.showSaveDialog(window);
        if (option != JFileChooser.APPROVE_OPTION) return;
        File fileToSave = ModManagerUtils.forceFileExtension(chooser.getSelectedFile(), ".RTX");
        if (ModManagerUtils.confirmReplace(window, fileToSave)) {
            RtxDatabase modifiedDatabase = new RtxDatabase(rtxDatabase);
            
            // Update only the filtered entries that are currently shown
            int fieldIndex = 0;
            for (RtxEntry entry : rtxDatabase.stream().toList()) {
                if (matchesFilter(entry)) {
                    if (fieldIndex < subtitleFields.size()) {
                        entry.setSubtitle(subtitleFields.get(fieldIndex).getText());
                        fieldIndex++;
                    }
                }
            }
            
            try {
                modifiedDatabase.writeFile(fileToSave);
            } catch (IOException e) {
                ModManagerUtils.showError(window, "Failed to save RTX file: " + fileToSave.getPath());
            }
        }
    }

    public void loadChangesFile(File fileToLoad) {
        try (BufferedReader reader = new BufferedReader(new FileReader(fileToLoad))) {
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                String[] entry = line.split("\t");
                String subtitle = entry.length < 3 ? "" : entry[2];
                int index = Integer.parseInt(entry[0]);
                
                // Find the field index in the filtered list
                int fieldIndex = 0;
                int rtxIndex = 0;
                boolean found = false;
                for (RtxEntry rtxEntry : rtxDatabase.stream().toList()) {
                    if (matchesFilter(rtxEntry)) {
                        if (rtxIndex == index) {
                            found = true;
                            break;
                        }
                        fieldIndex++;
                    }
                    rtxIndex++;
                }
                
                if (found && fieldIndex < subtitleFields.size()) {
                    subtitleFields.get(fieldIndex).setText(subtitle);
                    subtitleFields.get(fieldIndex).setBackground(MODIFIED_COLOR);
                    subtitleFields.get(fieldIndex).setCaretPosition(0);
                } else if (index >= rtxDatabase.size()) {
                    addRtxEntry(entry[1], subtitle);
                }
            }
        } catch (IOException e) {
            ModManagerUtils.showError(window, "Failed to read changes from file: " + fileToLoad.getPath());
        }
    }

    private void saveChangesFile(File fileToSave) {
        try (BufferedWriter writer = new BufferedWriter(new FileWriter(fileToSave))) {
            // Iterate through all entries in the database
            int fieldIndex = 0;
            for (int i = 0; i < rtxDatabase.size(); i++) {
                RtxEntry rtxEntry = rtxDatabase.get(i);
                
                // Check if this entry is currently filtered/shown
                if (matchesFilter(rtxEntry)) {
                    if (fieldIndex < subtitleFields.size()) {
                        JTextField subtitleField = subtitleFields.get(fieldIndex);
                String text = subtitleField.getText();
                if (subtitleField.getBackground().equals(MODIFIED_COLOR)) {
                    writer.write(i + "\t" + rtxEntry.getLabel() + "\t" + text);
                    writer.newLine();
                        }
                        fieldIndex++;
                    }
                }
            }
        } catch (IOException e) {
            ModManagerUtils.showError(window, "Failed to save changes to file: " + fileToSave.getPath());
        }
    }

    private void saveToMod() {
        Mod mod = RedguardModManager.showModSelectionDialog(window, "Choose a mod to save dialogue changes.",
                "Save to Mod");
        if (mod == null) return;
        File changesFile = RedguardModManager.getModPath(mod).resolve(RedguardModManager.RTX_CHANGES).toFile();
        saveChangesFile(changesFile);
        if (changesFile.length() == 0) {
            if (changesFile.delete()) {
                logger.info("Deleted empty changes file: " + changesFile.getPath());
            } else {
                ModManagerUtils.showError(window, "Failed to delete empty changes file: " + changesFile.getPath());
            }
        }
    }

    private void addRtxEntry() {
        String labelStr = JOptionPane.showInputDialog(window, "Enter dialogue label:", "Add Dialogue Entry", JOptionPane.QUESTION_MESSAGE);
        // User canceled or exited the dialog
        if (labelStr == null) {
            return;
        }
        // Check if label is blank
        String trimmedLabel = labelStr.trim();
        if (trimmedLabel.isEmpty()) {
            ModManagerUtils.showWarning(window, "Dialogue label cannot be blank.");
            addRtxEntry();
            return;
        }
        addRtxEntry(trimmedLabel, "");
    }

    /**
     * Add dialogue entry if it's not a duplicate, or throw an error message.
     *
     * @param labelStr    The label to give the entry
     * @param subtitleStr The subtitle to give the entry
     */
    private void addRtxEntry(String labelStr, String subtitleStr) {
        if (!rtxDatabase.hasLabel(labelStr)) {
            RtxEntry newEntry = new RtxEntry(labelStr, subtitleStr);
            rtxDatabase.add(newEntry);
            createTextField(newEntry);
            packGUI();
            JScrollBar vertical = scrollPane.getVerticalScrollBar();
            vertical.setValue(vertical.getMaximum());
            subtitleFields.getLast().requestFocus();
        } else {
            ModManagerUtils.showError(window, "The dialogue label " + labelStr + " is already in use.");
        }
    }

    private void deleteSelectedRtxEntry() {
        if (!checkHasSelection()) return;
        int shouldDelete = JOptionPane.showConfirmDialog(window, "Are you sure you want to delete "
                + selectedRtxEntry.getLabel() + "?", "Confirm deletion", JOptionPane.YES_NO_OPTION);
        if (shouldDelete == JOptionPane.YES_OPTION) {
            if (currentAudioClip != null) {
                currentAudioClip.stop();
            }
            int index = rtxDatabase.indexOf(selectedRtxEntry);
            JTextField textFieldToDelete = subtitleFields.get(index);
            // redo layout so text field below the one being deleted moves to its place
            if (index < subtitleFields.size() - 1) {
                JTextField nextTextField = subtitleFields.get(index + 1);
                if (index == 0) {
                    dialogueListLayout.putConstraint(SpringLayout.NORTH, nextTextField, 10, SpringLayout.NORTH, dialogueListPanel);
                } else {
                    JTextField previousTextField = subtitleFields.get(index - 1);
                    dialogueListLayout.putConstraint(SpringLayout.NORTH, nextTextField, 10, SpringLayout.SOUTH, previousTextField);
                }
            }
            subtitleFields.remove(index);
            dialogueListPanel.remove(textFieldToDelete);
            dialogueListPanel.remove(selectedLabelPanel);
            rtxDatabase.remove(selectedRtxEntry);
            packGUI();
        }
    }

    private boolean checkHasSelection() {
        if (selectedRtxEntry != null) {
            return true;
        } else {
            JOptionPane.showMessageDialog(window, "No dialogue label selected.", "No selection", JOptionPane.INFORMATION_MESSAGE);
        }
        return false;
    }

    private boolean checkHasAudio() {
        if (checkHasSelection()) {
            if (selectedRtxEntry.hasAudio()) {
                return true;
            } else {
                JOptionPane.showMessageDialog(window, "Selected dialogue label has no audio.", "No audio", JOptionPane.INFORMATION_MESSAGE);
            }
        }
        return false;
    }

    private void playOrStopSelectedAudio() {
        if (currentAudioClip != null) {
            currentAudioClip.stop();
        } else if (checkHasAudio()) {
            try {
                currentAudioClip = selectedRtxEntry.playAudio();
                playStopButton.setText("⏹");
                currentAudioClip.addLineListener(_ -> {
                    if (!currentAudioClip.isRunning()) {
                        playStopButton.setText("▶");
                        currentAudioClip = null;
                    }
                });
            } catch (IOException e) {
                ModManagerUtils.showError(window, "Failed to play audio: " + selectedRtxEntry.getLabel());
            }
        }
    }

    private void exportSelectedAudio() {
        if (!checkHasAudio()) return;
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Export Audio File");
        chooser.setFileFilter(new FileNameExtensionFilter("WAV files (*.wav)", "wav"));
        chooser.setAcceptAllFileFilterUsed(false);
        chooser.setSelectedFile(new File(Utils.validFilename(selectedRtxEntry.getLabel())));
        int option = chooser.showSaveDialog(window);
        if (option == JFileChooser.APPROVE_OPTION) {
            File file = ModManagerUtils.forceFileExtension(chooser.getSelectedFile(), ".wav");
            if (ModManagerUtils.confirmReplace(window, file)) {
                exportAudio(selectedRtxEntry, file);
            }
        }
    }

    private void exportAudio(RtxEntry rtxEntry, File fileToSave) {
        if (!rtxEntry.hasAudio()) return;
        try {
            AudioSystem.write(rtxEntry.audioInputStream(), AudioFileFormat.Type.WAVE, fileToSave);
        } catch (IOException e) {
            ModManagerUtils.showError(window, "Failed to write audio to file: " + fileToSave.getPath());
        }
    }

    private void exportAllAudio() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Export All Audio Files as WAVs");
        chooser.setSelectedFile(new File("Redguard Audio"));

        int option = chooser.showSaveDialog(window);
        if (option == JFileChooser.APPROVE_OPTION) {
            File selectedFile = chooser.getSelectedFile();
            if (!selectedFile.mkdir()) {
                ModManagerUtils.showError(window, "Failed to create folder: " + selectedFile.getPath());
                return;
            }
            rtxDatabase.stream().forEach(rtxEntry -> exportAudio(rtxEntry, new File(selectedFile + "/" + Utils.validFilename(rtxEntry.getLabel()) + ".wav")));
        }
    }

    /**
     * Analyze NPCs automatically by finding patterns in dialogue codes and text.
     */
    private void analyzeNPCs() {
        StringBuilder analysis = new StringBuilder();
        analysis.append("=== ANÁLISIS AUTOMÁTICO DE NPCs ===\n\n");
        
        // Group by NPC names found in subtitles
        java.util.Map<String, java.util.List<RtxEntry>> npcGroups = new java.util.HashMap<>();
        java.util.Map<String, java.util.List<RtxEntry>> prefixGroups = new java.util.HashMap<>();
        
        for (RtxEntry entry : rtxDatabase.stream().toList()) {
            String subtitle = entry.getSubtitle().toLowerCase();
            String label = entry.getLabel().toLowerCase();
            
            // Group by 3-character prefixes
            String prefix = label.length() >= 3 ? label.substring(0, 3) : label;
            prefixGroups.computeIfAbsent(prefix, k -> new java.util.ArrayList<>()).add(entry);
            
            // Find NPC names in subtitles
            String[] npcNames = {"brennan", "cyrus", "imperial", "guard", "soldier", "merchant", "captain", "commander", "sir", "citizen"};
            for (String npcName : npcNames) {
                if (subtitle.contains(npcName)) {
                    npcGroups.computeIfAbsent(npcName, k -> new java.util.ArrayList<>()).add(entry);
                }
            }
        }
        
        // Show NPCs found by name
        analysis.append("👥 NPCs DETECTADOS POR NOMBRE:\n");
        npcGroups.entrySet().stream()
                .sorted(java.util.Map.Entry.<String, java.util.List<RtxEntry>>comparingByValue((a, b) -> Integer.compare(b.size(), a.size())))
                .forEach(entry -> {
                    String npcName = entry.getKey();
                    java.util.List<RtxEntry> entries = entry.getValue();
                    analysis.append(String.format("• %s: %d diálogos\n", npcName.toUpperCase(), entries.size()));
                    
                    // Show unique codes for this NPC
                    java.util.Set<String> codes = new java.util.HashSet<>();
                    for (RtxEntry rtxEntry : entries) {
                        codes.add(rtxEntry.getLabel().toUpperCase());
                    }
                    analysis.append(String.format("  Códigos: %s\n", String.join(", ", codes)));
                    
                    // Show examples
                    for (int i = 0; i < Math.min(2, entries.size()); i++) {
                        RtxEntry rtxEntry = entries.get(i);
                        String subtitle = rtxEntry.getSubtitle();
                        if (subtitle.length() > 50) subtitle = subtitle.substring(0, 47) + "...";
                        analysis.append(String.format("  - %s: %s\n", rtxEntry.getLabel(), subtitle));
                    }
                    analysis.append("\n");
                });
        
        // Show prefix analysis
        analysis.append("📋 PREFIJOS DE CÓDIGOS (más comunes):\n");
        prefixGroups.entrySet().stream()
                .sorted(java.util.Map.Entry.<String, java.util.List<RtxEntry>>comparingByValue((a, b) -> Integer.compare(b.size(), a.size())))
                .limit(15)
                .forEach(entry -> {
                    String prefix = entry.getKey();
                    java.util.List<RtxEntry> entries = entry.getValue();
                    analysis.append(String.format("• %s: %d diálogos\n", prefix.toUpperCase(), entries.size()));
                    
                    // Try to identify NPC for this prefix
                    String identifiedNPC = identifyNPCForPrefix(entries);
                    if (!identifiedNPC.equals("unknown")) {
                        analysis.append(String.format("  → Probablemente: %s\n", identifiedNPC.toUpperCase()));
                    }
                    
                    // Analyze conversation patterns
                    if (prefix.length() >= 2) {
                        analyzeConversationPattern(prefix, entries, analysis);
                    }
                });
        
        analysis.append("\n💡 CÓMO USAR EL FILTRO:\n");
        analysis.append("• Escribe el nombre del NPC (ej: 'brennan', 'cyrus')\n");
        analysis.append("• Escribe el prefijo del código (ej: 'pbl', 'bdt')\n");
        analysis.append("• Escribe cualquier palabra del diálogo\n");
        analysis.append("• El filtro busca automáticamente en el contenido del texto\n");
        
        // Show in dialog
        JTextArea textArea = new JTextArea(analysis.toString());
        textArea.setEditable(false);
        textArea.setFont(new java.awt.Font("Courier New", java.awt.Font.PLAIN, 11));
        
        JScrollPane scrollPane = new JScrollPane(textArea);
        scrollPane.setPreferredSize(new Dimension(700, 500));
        
        JOptionPane.showMessageDialog(window, scrollPane, "Análisis de NPCs", JOptionPane.INFORMATION_MESSAGE);
    }

    /**
     * Identify NPC by analyzing first character patterns and subtitle content.
     */
    private String identifyNPCByFirstChar(char firstChar, java.util.List<RtxEntry> entries) {
        // Count mentions of NPC names in subtitles
        java.util.Map<String, Integer> nameCounts = new java.util.HashMap<>();
        
        for (RtxEntry entry : entries) {
            String subtitle = entry.getSubtitle().toLowerCase();
            String[] npcNames = {"brennan", "cyrus", "imperial", "guard", "soldier", "merchant", "captain"};
            for (String npcName : npcNames) {
                if (subtitle.contains(npcName)) {
                    nameCounts.put(npcName, nameCounts.getOrDefault(npcName, 0) + 1);
                }
            }
        }
        
        // Find most mentioned NPC name
        return nameCounts.entrySet().stream()
                .max(java.util.Map.Entry.comparingByValue())
                .map(java.util.Map.Entry::getKey)
                .orElse("unknown");
    }

    /**
     * Identify NPC for a prefix by analyzing the content of dialogues.
     */
    private String identifyNPCForPrefix(java.util.List<RtxEntry> entries) {
        // Count mentions of NPC names in subtitles
        java.util.Map<String, Integer> nameCounts = new java.util.HashMap<>();
        
        for (RtxEntry entry : entries) {
            String subtitle = entry.getSubtitle().toLowerCase();
            String[] npcNames = {"brennan", "cyrus", "imperial", "guard", "soldier", "merchant", "captain", "commander", "sir", "citizen", "prnell", "favis", "gorrick", "torch", "compass", "feather", "iszara", "league", "maiko", "pirates"};
            for (String npcName : npcNames) {
                if (subtitle.contains(npcName)) {
                    nameCounts.put(npcName, nameCounts.getOrDefault(npcName, 0) + 1);
                }
            }
        }
        
        // Find most mentioned NPC name
        return nameCounts.entrySet().stream()
                .max(java.util.Map.Entry.comparingByValue())
                .map(java.util.Map.Entry::getKey)
                .orElse("unknown");
    }

    /**
     * Analyze conversation patterns for a specific prefix.
     */
    private void analyzeConversationPattern(String prefix, java.util.List<RtxEntry> entries, StringBuilder analysis) {
        // Analyze the pattern of suffixes
        java.util.Map<Character, Integer> suffixCounts = new java.util.HashMap<>();
        for (RtxEntry entry : entries) {
            String label = entry.getLabel().toLowerCase();
            if (label.length() > prefix.length()) {
                char suffix = label.charAt(prefix.length());
                suffixCounts.put(suffix, suffixCounts.getOrDefault(suffix, 0) + 1);
            }
        }
        
        // Detect conversation patterns
        if (suffixCounts.size() > 1) {
            analysis.append("  Patrón de conversación: ");
            suffixCounts.entrySet().stream()
                    .sorted(java.util.Map.Entry.<Character, Integer>comparingByValue().reversed())
                    .forEach(suffixEntry -> {
                        char suffix = suffixEntry.getKey();
                        int count = suffixEntry.getValue();
                        String meaning = getSuffixMeaning(suffix, entries);
                        analysis.append(String.format("%c(%d,%s) ", suffix, count, meaning));
                    });
            analysis.append("\n");
            
            // Try to detect NPC conversation pattern
            String pattern = detectNPCPattern(prefix, entries);
            if (!pattern.isEmpty()) {
                analysis.append(String.format("  → %s\n", pattern));
            }
        }
    }

    /**
     * Get the meaning of a suffix based on common patterns.
     */
    private String getSuffixMeaning(char suffix, java.util.List<RtxEntry> entries) {
        // Look for common patterns
        for (RtxEntry entry : entries) {
            String label = entry.getLabel().toLowerCase();
            if (label.endsWith(String.valueOf(suffix))) {
                String subtitle = entry.getSubtitle().toLowerCase();
                
                // Question patterns
                if (subtitle.contains("?") || subtitle.contains("what") || subtitle.contains("who") || 
                    subtitle.contains("where") || subtitle.contains("when") || subtitle.contains("why")) {
                    return "pregunta";
                }
                
                // Response patterns
                if (subtitle.contains("yes") || subtitle.contains("no") || subtitle.contains("ha!") ||
                    subtitle.contains("damn") || subtitle.contains("sure")) {
                    return "respuesta";
                }
                
                // Continuation patterns
                if (subtitle.contains("just") || subtitle.contains("yesterday") || subtitle.contains("always")) {
                    return "continuación";
                }
            }
        }
        
        return "otro";
    }

    /**
     * Detect NPC conversation pattern like "P=Prnell, F=Favis" or advanced patterns.
     */
    private String detectNPCPattern(String prefix, java.util.List<RtxEntry> entries) {
        if (prefix.length() >= 2) {
            char first = prefix.charAt(0);
            char second = prefix.charAt(1);
            
            // Check if this looks like a conversation pattern
            String combinedContent = entries.stream()
                    .map(RtxEntry::getSubtitle)
                    .map(String::toLowerCase)
                    .reduce("", (a, b) -> a + " " + b);
            
            // Analyze 4-character codes (like GTOC, GCOC)
            if (prefix.length() == 4) {
                return analyze4CharPattern(prefix, combinedContent);
            }
            
            // Analyze 5-character codes (like GTOCA, GCOCA)
            if (prefix.length() == 5) {
                return analyze5CharPattern(prefix, combinedContent);
            }
            
            // Standard 2-character pattern
            String firstNPC = identifyNPCFromChar(first, combinedContent);
            String secondNPC = identifyNPCFromChar(second, combinedContent);
            
            if (!firstNPC.isEmpty() && !secondNPC.isEmpty()) {
                return String.format("%c=%s, %c=%s", 
                        Character.toUpperCase(first), firstNPC.toUpperCase(),
                        Character.toUpperCase(second), secondNPC.toUpperCase());
            }
        }
        
        return "";
    }

    /**
     * Analyze 4-character patterns like GTOC, GCOC.
     */
    private String analyze4CharPattern(String code, String content) {
        if (code.length() < 4) return "";
        
        char g = code.charAt(0); // Gorrick
        char second = code.charAt(1); // Topic/Question
        char third = code.charAt(2); // Special rule
        char fourth = code.charAt(3); // Position
        
        StringBuilder pattern = new StringBuilder();
        pattern.append(String.format("%c=Gorrick, ", g));
        
        // Identify topic based on second character
        String topic = identifyTopicFromChar(second, content);
        if (!topic.isEmpty()) {
            pattern.append(String.format("%c=%s, ", second, topic));
        }
        
        // Special rules for third character
        if (third == '1') {
            pattern.append("3rd=1 (special rule), ");
        } else {
            pattern.append(String.format("%c=?, ", third));
        }
        
        // Fourth character position
        String position = getPositionMeaning(fourth);
        pattern.append(String.format("%c=%s", fourth, position));
        
        return pattern.toString();
    }

    /**
     * Analyze 5-character patterns.
     */
    private String analyze5CharPattern(String code, String content) {
        if (code.length() < 5) return "";
        
        char g = code.charAt(0); // Gorrick
        char second = code.charAt(1); // Topic/Question
        char third = code.charAt(2); // Special rule or continuation
        char fourth = code.charAt(3); // Additional info
        char fifth = code.charAt(4); // Position
        
        StringBuilder pattern = new StringBuilder();
        pattern.append(String.format("%c=Gorrick, ", g));
        
        // Identify topic based on second character
        String topic = identifyTopicFromChar(second, content);
        if (!topic.isEmpty()) {
            pattern.append(String.format("%c=%s, ", second, topic));
        }
        
        // Special rules for 5-character codes
        if (third == '1') {
            pattern.append("3rd=1 (5-char rule), ");
        } else {
            pattern.append(String.format("%c=?, ", third));
        }
        
        pattern.append(String.format("%c=?, %c=%s", fourth, fifth, getPositionMeaning(fifth)));
        
        return pattern.toString();
    }

    /**
     * Identify topic from character based on your research.
     */
    private String identifyTopicFromChar(char c, String content) {
        switch (c) {
            case 't':
                if (content.contains("torch")) return "Torch";
                break;
            case 'c':
                if (content.contains("compass")) return "Compass";
                break;
            case 'f':
                if (content.contains("feather")) return "Feather";
                break;
            case 'i':
                if (content.contains("iszara")) return "Iszara";
                break;
            case 'l':
                if (content.contains("league") || content.contains("pirates")) return "League";
                break;
            case 'm':
                if (content.contains("maiko")) return "Maiko";
                break;
        }
        return "";
    }

    /**
     * Get position meaning for the last character.
     */
    private String getPositionMeaning(char c) {
        switch (c) {
            case 'a': return "inicio";
            case 'b': return "continuación";
            case 'c': return "respuesta";
            case 'd': return "final";
            default: return "otro";
        }
    }

    /**
     * Try to identify NPC from a character and content.
     */
    private String identifyNPCFromChar(char c, String content) {
        switch (c) {
            case 'p':
                if (content.contains("prnell")) return "prnell";
                break;
            case 'f':
                if (content.contains("favis")) return "favis";
                break;
            case 'b':
                if (content.contains("brennan")) return "brennan";
                break;
            case 'c':
                if (content.contains("cyrus")) return "cyrus";
                break;
            case 'g':
                if (content.contains("gorrick")) return "gorrick";
                break;
            case 't':
                if (content.contains("torch")) return "torch";
                break;
            case 'm':
                if (content.contains("maiko")) return "maiko";
                break;
            case 'i':
                if (content.contains("iszara")) return "iszara";
                break;
            case 'l':
                if (content.contains("league") || content.contains("pirates")) return "league";
                break;
        }
        return "";
    }
}