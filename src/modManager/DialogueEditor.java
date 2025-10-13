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
import java.util.Map;
import java.util.TreeMap;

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
    private JTextField experimentalFilterBar;
    private int lastFoundIndex;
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

        // Experimental filter bar for first letter filtering
        bottomPanel.add(new JLabel("Filtro Experimental (1ra letra):"));
        experimentalFilterBar = new JTextField(3);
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
        
        // Botón para filtrar por audio y organizar en carpetas
        JButton audioFilterButton = new JButton("🎙️ Filtrar Audio");
        audioFilterButton.setToolTipText("Filtrar diálogos con audio y organizar por carpeta de conversación");
        audioFilterButton.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseReleased(MouseEvent e) {
                filterByAudioAndOrganize();
            }
        });
        bottomPanel.add(audioFilterButton);

        // También agrega un botón para limpiar este filtro
        JButton clearAudioFilterButton = new JButton("✕ Audio");
        clearAudioFilterButton.setToolTipText("Limpiar filtro de audio");
        clearAudioFilterButton.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseReleased(MouseEvent e) {
                clearAudioFilter();
            }
        });
        bottomPanel.add(clearAudioFilterButton);
        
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
        
        // Button to validate audio format
        JButton validateAudioButton = new JButton("🔍 Validar Audio");
        validateAudioButton.setToolTipText("Valida el formato de los archivos de audio en RTX_Audio");
        validateAudioButton.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseReleased(MouseEvent e) {
                validateAudioFiles();
            }
        });
        bottomPanel.add(validateAudioButton);
        
        // Button to auto-convert audio files
        JButton convertAudioButton = new JButton("🔧 Convertir Audio");
        convertAudioButton.setToolTipText("Convierte automáticamente los archivos de audio al formato correcto");
        convertAudioButton.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseReleased(MouseEvent e) {
                convertAudioFiles();
            }
        });
        bottomPanel.add(convertAudioButton);
        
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
     * Check if an RtxEntry matches the current filter criteria.
     * Only supports experimental filter (first letter + final letters a-z).
     */
    private boolean matchesFilter(RtxEntry entry) {
        // If no experimental filter is active, show all entries
        if (currentExperimentalFilter.isEmpty()) {
            return true;
        }
        
        // Check experimental filter (first letter + final letters a-z)
        return matchesExperimentalFilter(entry);
    }

    /**
     * Apply experimental filter based on first letter and final letters a-z.
     * Automatically sorts by middle part (topic).
     */
    private void applyExperimentalFilter(String firstLetter) {
        if (firstLetter.length() != 1) {
            return; // Only accept single character
        }
        
        currentExperimentalFilter = firstLetter.toLowerCase();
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
     * Filtrar diálogos que tienen audio y organizarlos por carpeta de conversación.
     * Respeta el filtro actual (por letra) si está activo.
     */
    private void filterByAudioAndOrganize() {
        // Primero, aplicar filtro para mostrar solo entradas con audio Y que cumplan con el filtro actual
        List<RtxEntry> entriesWithAudio = rtxDatabase.stream()
                .filter(entry -> entry.hasAudio() && matchesFilter(entry))
                .toList();
        
        if (entriesWithAudio.isEmpty()) {
            ModManagerUtils.showWarning(window, "No se encontraron diálogos con archivos de audio que coincidan con el filtro actual.");
            return;
        }
        
        // Organizar por carpeta de conversación (parte media de la etiqueta)
        Map<String, List<RtxEntry>> conversationFolders = new TreeMap<>();
        
        for (RtxEntry entry : entriesWithAudio) {
            String label = entry.getLabel().toLowerCase();
            String folderName = getConversationFolderName(label);
            
            conversationFolders
                    .computeIfAbsent(folderName, k -> new ArrayList<>())
                    .add(entry);
        }
        
        // Mostrar información sobre el filtro actual
        String filterInfo = "";
        if (!currentExperimentalFilter.isEmpty()) {
            filterInfo = String.format("\n🔍 Filtro actual: '%s'", currentExperimentalFilter.toUpperCase());
        }
        
        // Mostrar diálogo con la organización propuesta
        showAudioOrganizationDialog(conversationFolders, filterInfo);
    }

 
    /**
     * Mostrar diálogo con la organización propuesta de archivos de audio.
     */
    private void showAudioOrganizationDialog(Map<String, List<RtxEntry>> conversationFolders, String filterInfo) {
        StringBuilder organizationInfo = new StringBuilder();
        organizationInfo.append("=== ORGANIZACIÓN DE AUDIOS POR CONVERSACIÓN ===\n");
        organizationInfo.append(filterInfo).append("\n\n");
        
        int totalAudios = 0;
        int totalFolders = conversationFolders.size();
        
        for (Map.Entry<String, List<RtxEntry>> folder : conversationFolders.entrySet()) {
            String folderName = folder.getKey();
            List<RtxEntry> entries = folder.getValue();
            
            //organizationInfo.append(String.format("📁 CARPETA: %s\n", folderName.toUpperCase()));
            //organizationInfo.append(String.format("   Archivos: %d\n", entries.size()));
            
            // Mostrar los primeros 3 archivos como ejemplo
            for (int i = 0; i < Math.min(3, entries.size()); i++) {
                RtxEntry entry = entries.get(i);
                //organizationInfo.append(String.format("   • %s.wav\n", entry.getLabel()));
            }
            
            if (entries.size() > 3) {
                //organizationInfo.append(String.format("   ... y %d más\n", entries.size() - 3));
            }
            
            //organizationInfo.append("\n");
            totalAudios += entries.size();
        }
        
        organizationInfo.append("==================\n");
        organizationInfo.append(String.format("Total carpetas: %d\n", totalFolders));
        organizationInfo.append(String.format("Total archivos de audio: %d\n\n", totalAudios));
        
        // Opciones para el usuario
        Object[] options = {"Aplicar Filtro", "Exportar Organizados", "Cancelar"};
        int choice = JOptionPane.showOptionDialog(
                window,
                organizationInfo.toString(),
                "Organización de Audios por Conversación",
                JOptionPane.DEFAULT_OPTION,
                JOptionPane.INFORMATION_MESSAGE,
                null,
                options,
                options[0]
        );
        
        switch (choice) {
            case 0: // Aplicar Filtro
                applyAudioFilter(conversationFolders);
                break;
            case 1: // Exportar Organizados
                exportOrganizedAudio(conversationFolders);
                break;
            // case 2: Cancelar - no hacer nada
        }
    }

    /**
     * Aplicar filtro para mostrar solo los diálogos con audio organizados por conversación.
     * Mantiene el filtro actual si existe.
     */
    private void applyAudioFilter(Map<String, List<RtxEntry>> conversationFolders) {
        // NO limpiar filtro experimental si está activo - mantenerlo
        // currentExperimentalFilter se mantiene igual
        // experimentalFilterBar se mantiene igual
        
        // Crear una lista plana de todas las entradas con audio
        List<RtxEntry> allAudioEntries = conversationFolders.values().stream()
                .flatMap(List::stream)
                .sorted((e1, e2) -> {
                    // Ordenar primero por carpeta de conversación, luego por letra final
                    String folder1 = getConversationFolderName(e1.getLabel().toLowerCase());
                    String folder2 = getConversationFolderName(e2.getLabel().toLowerCase());
                    
                    int folderCompare = folder1.compareTo(folder2);
                    if (folderCompare != 0) {
                        return folderCompare;
                    }
                    
                    // Si misma carpeta, ordenar por letra final (a, b, c, d...)
                    char last1 = e1.getLabel().charAt(e1.getLabel().length() - 1);
                    char last2 = e2.getLabel().charAt(e2.getLabel().length() - 1);
                    return Character.compare(last1, last2);
                })
                .toList();
        
        // Actualizar la interfaz para mostrar solo estas entradas
        refreshAudioFilteredList(allAudioEntries);
        
        String filterInfo = currentExperimentalFilter.isEmpty() ? "" : String.format(" (con filtro '%s')", currentExperimentalFilter.toUpperCase());
        JOptionPane.showMessageDialog(window, 
                String.format("Filtro aplicado: Mostrando %d diálogos con audio organizados en %d conversaciones%s",
                        allAudioEntries.size(), conversationFolders.size(), filterInfo),
                "Filtro de Audio", 
                JOptionPane.INFORMATION_MESSAGE);
    }

    /**
     * Refrescar la lista mostrando solo las entradas filtradas por audio.
     */
    private void refreshAudioFilteredList(List<RtxEntry> audioEntries) {
        // Guardar modificaciones actuales antes de refrescar
        saveCurrentModifications();
        
        // Limpiar campos existentes
        subtitleFields.clear();
        dialogueListPanel.removeAll();
        
        // Recrear campos de texto solo con entradas de audio
        for (RtxEntry entry : audioEntries) {
            createTextField(entry);
        }
        
        // Actualizar tamaño del panel y refrescar
        dialogueListPanel.setPreferredSize(new Dimension(0, 10 + subtitleFields.size() * 30));
        dialogueListPanel.revalidate();
        dialogueListPanel.repaint();
        
        // Reiniciar selección
        selectedRtxEntry = null;
        selectedLabelPanel = null;
        lastFoundIndex = 0;
    }

    /**
     * Exportar archivos de audio organizados en carpetas por conversación.
     */
    private void exportOrganizedAudio(Map<String, List<RtxEntry>> conversationFolders) {
        // Pedir al usuario que seleccione la carpeta destino
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Seleccionar carpeta para exportar audios organizados");
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        
        int option = chooser.showSaveDialog(window);
        if (option != JFileChooser.APPROVE_OPTION) {
            return;
        }
        
        File mainAudioFolder = chooser.getSelectedFile();
        
        // Crear la carpeta principal si no existe
        if (!mainAudioFolder.exists()) {
            if (!mainAudioFolder.mkdirs()) {
                ModManagerUtils.showError(window, "No se pudo crear la carpeta principal: " + mainAudioFolder.getPath());
                return;
            }
        }
        
        // Confirmar exportación
        int totalAudios = conversationFolders.values().stream().mapToInt(List::size).sum();
        int result = JOptionPane.showConfirmDialog(window,
                String.format("Se exportarán %d archivos de audio organizados en %d carpetas de conversación.\n\n" +
                        "Estructura:\n" +
                        "%s/\n" +
                        "├── carpeta1/\n" +
                        "│   ├── audio1a.wav\n" +
                        "│   ├── audio1b.wav\n" +
                        "│   └── ...\n" +
                        "├── carpeta2/\n" +
                        "│   ├── audio2a.wav\n" +
                        "│   └── ...\n" +
                        "└── ...\n\n" +
                        "¿Continuar?", totalAudios, conversationFolders.size(), mainAudioFolder.getName()),
                "Confirmar Exportación Organizada",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.QUESTION_MESSAGE);
        
        if (result != JOptionPane.YES_OPTION) {
            return;
        }
        
        // Exportar archivos organizados en carpetas
        int exportedCount = 0;
        int folderCount = 0;
        int errorCount = 0;
        
        for (Map.Entry<String, List<RtxEntry>> folder : conversationFolders.entrySet()) {
            String folderName = folder.getKey();
            List<RtxEntry> entries = folder.getValue();
            
            // Crear subcarpeta para esta conversación
            File conversationFolder = new File(mainAudioFolder, folderName);
            if (!conversationFolder.exists()) {
                if (!conversationFolder.mkdirs()) {
                    ModManagerUtils.showError(window, "No se pudo crear la carpeta: " + conversationFolder.getPath());
                    errorCount++;
                    continue;
                }
            }
            
            // Exportar cada archivo de audio en esta conversación
            for (RtxEntry entry : entries) {
                if (entry.hasAudio()) {
                    File audioFile = new File(conversationFolder, entry.getLabel() + ".wav");
                    try {
                        AudioSystem.write(entry.audioInputStream(), AudioFileFormat.Type.WAVE, audioFile);
                        exportedCount++;
                    } catch (IOException e) {
                        logger.warning("Error exporting audio file " + audioFile.getPath() + ": " + e.getMessage());
                        errorCount++;
                    }
                }
            }
            
            folderCount++;
        }
        
        // Mostrar resumen
        StringBuilder message = new StringBuilder();
        message.append(String.format(
                "✅ Exportación completada:\n" +
                "• Archivos exportados: %d/%d\n" +
                "• Carpetas creadas: %d\n" +
                "• Errores: %d\n" +
                "• Ubicación: %s\n\n",
                exportedCount, totalAudios, folderCount, errorCount, mainAudioFolder.getPath()));
        
        message.append("La estructura de carpetas ayudará a organizar:\n");
        message.append("• Cada carpeta representa una conversación\n");
        message.append("• Los archivos dentro siguen la secuencia a, b, c, d...\n");
        message.append("• Fácil localización de diálogos relacionados\n\n");
        
        // Mostrar estructura creada
        message.append("Estructura creada:\n");
        for (Map.Entry<String, List<RtxEntry>> folder : conversationFolders.entrySet()) {
            String folderName = folder.getKey();
            List<RtxEntry> entries = folder.getValue();
            message.append(String.format("📁 %s/ (%d archivos)\n", folderName, entries.size()));
        }
        
        JOptionPane.showMessageDialog(window, message.toString(),
                "Exportación Organizada Completada", 
                errorCount > 0 ? JOptionPane.WARNING_MESSAGE : JOptionPane.INFORMATION_MESSAGE);
    }

    /**
     * Limpiar filtro de audio y mostrar todos los diálogos nuevamente.
     */
    private void clearAudioFilter() {
        refreshDialogueList();
        // Mensaje de confirmación corregido
        JOptionPane.showMessageDialog(window, 
                "Filtro de audio limpiado - mostrando todos los diálogos",
                "Filtro Limpiado", 
                JOptionPane.INFORMATION_MESSAGE);
    }

    /**
     * Guardar las modificaciones actuales antes de refrescar la lista.
     */
    private void saveCurrentModifications() {
        for (int i = 0; i < subtitleFields.size(); i++) {
            JTextField textField = subtitleFields.get(i);
            if (textField.getBackground().equals(MODIFIED_COLOR)) {
                // Encontrar la entrada RtxEntry correspondiente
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
            
            // Show success message with instructions
            String message = String.format(
                    "✅ Se exportaron %d diálogos filtrados a:\n%s\n\n" +
                    "📝 PASOS PARA TRADUCIR:\n" +
                    "1. Abre el archivo con un editor de texto (Notepad++, VS Code, etc.)\n" +
                    "2. Traduce SOLO los textos después del segundo TAB\n" +
                    "   Ejemplo: 0<TAB>kria<TAB>Aquí traduces el texto\n" +
                    "3. Guarda el archivo (Ctrl+S)\n" +
                    "4. En el Mod Manager principal, presiona 'Apply Changes'\n" +
                    "5. ¡Los diálogos traducidos aparecerán en el juego!\n\n" +
                    "🎙️ PARA REEMPLAZAR AUDIO (opcional):\n" +
                    "1. En Audacity/editor de audio, exporta como WAV con:\n" +
                    "   - Mono (1 canal)\n" +
                    "   - 11025 Hz o 22050 Hz\n" +
                    "   - Signed 16-bit PCM\n" +
                    "2. Nombra el archivo igual al código (ej: kria.wav)\n" +
                    "3. Ponlo en la carpeta RTX_Audio del mod\n" +
                    "4. Presiona 'Apply Changes' en el Mod Manager\n\n" +
                    "⚠️ NO modifiques el índice ni el código (columnas 1 y 2)\n" +
                    "⚠️ Mantén los TABs como separadores entre columnas",
                    exportedCount, changesFile.getPath());
            
            JOptionPane.showMessageDialog(window, message,
                    "Exportación Exitosa", 
                    JOptionPane.INFORMATION_MESSAGE);
            
            logger.info("Exported " + exportedCount + " filtered dialogues to: " + changesFile.getPath());
            
        } catch (IOException e) {
            ModManagerUtils.showError(window, "Error al exportar diálogos: " + e.getMessage());
        }
    }

    /**
     * Validate audio files in the RTX_Audio folder to ensure they have the correct format.
     */
    private void validateAudioFiles() {
        // Ask user to select a mod
        Mod mod = RedguardModManager.showModSelectionDialog(window, 
                "Elige un mod para validar sus archivos de audio.",
                "Validar Audio");
        if (mod == null) return;
        
        // Get the RTX_Audio folder path
        File audioFolder = RedguardModManager.getModPath(mod).resolve(RedguardModManager.RTX_AUDIO_FOLDER).toFile();
        
        if (!audioFolder.exists() || !audioFolder.isDirectory()) {
            ModManagerUtils.showWarning(window, "La carpeta RTX_Audio no existe en este mod.");
            return;
        }
        
        File[] audioFiles = audioFolder.listFiles((dir, name) -> name.toLowerCase().endsWith(".wav"));
        
        if (audioFiles == null || audioFiles.length == 0) {
            ModManagerUtils.showWarning(window, "No se encontraron archivos .wav en la carpeta RTX_Audio.");
            return;
        }
        
        StringBuilder report = new StringBuilder();
        report.append("=== VALIDACIÓN DE ARCHIVOS DE AUDIO ===\n\n");
        
        int validCount = 0;
        int invalidCount = 0;
        
        for (File audioFile : audioFiles) {
            try {
                AudioInputStream audioInputStream = AudioSystem.getAudioInputStream(audioFile);
                AudioFormat format = audioInputStream.getFormat();
                
                String filename = audioFile.getName();
                float sampleRate = format.getSampleRate();
                int channels = format.getChannels();
                int sampleSizeInBits = format.getSampleSizeInBits();
                
                boolean isValidSampleRate = (sampleRate == 11025.0f || sampleRate == 22050.0f);
                boolean isValidChannels = (channels == 1);
                boolean isValidBitDepth = (sampleSizeInBits == 16);
                
                if (isValidSampleRate && isValidChannels && isValidBitDepth) {
                    report.append(String.format("✅ %s\n", filename));
                    report.append(String.format("   %d Hz, Mono, 16-bit\n\n", (int)sampleRate));
                    validCount++;
                } else {
                    report.append(String.format("❌ %s\n", filename));
                    report.append(String.format("   Actual: %.0f Hz, %s, %d-bit\n", 
                            sampleRate, 
                            channels == 1 ? "Mono" : "Stereo",
                            sampleSizeInBits));
                    report.append("   Esperado: 11025 o 22050 Hz, Mono, 16-bit\n");
                    
                    if (!isValidSampleRate) {
                        report.append("   ⚠️ Sample rate incorrecto\n");
                    }
                    if (!isValidChannels) {
                        report.append("   ⚠️ Debe ser Mono (1 canal)\n");
                    }
                    if (!isValidBitDepth) {
                        report.append("   ⚠️ Debe ser 16-bit PCM\n");
                    }
                    report.append("\n");
                    invalidCount++;
                }
                
                audioInputStream.close();
            } catch (Exception e) {
                report.append(String.format("❌ %s\n", audioFile.getName()));
                report.append(String.format("   Error: %s\n\n", e.getMessage()));
                invalidCount++;
            }
        }
        
        report.append("==================\n");
        report.append(String.format("Total: %d archivos\n", audioFiles.length));
        report.append(String.format("✅ Válidos: %d\n", validCount));
        report.append(String.format("❌ Inválidos: %d\n", invalidCount));
        
        if (invalidCount > 0) {
            report.append("\n💡 CÓMO CORREGIR EN AUDACITY:\n");
            report.append("1. Abre el archivo\n");
            report.append("2. Menú 'Tracks' → 'Mix' → 'Mix Stereo Down to Mono'\n");
            report.append("3. Menú 'Tracks' → 'Resample' → 11025 o 22050 Hz\n");
            report.append("4. Exporta: File → Export → Export as WAV\n");
            report.append("5. Opciones: Signed 16-bit PCM\n");
        }
        
        // Show in dialog
        JTextArea textArea = new JTextArea(report.toString());
        textArea.setEditable(false);
        textArea.setFont(new java.awt.Font("Courier New", java.awt.Font.PLAIN, 11));
        
        JScrollPane scrollPane = new JScrollPane(textArea);
        scrollPane.setPreferredSize(new Dimension(600, 400));
        
        JOptionPane.showMessageDialog(window, scrollPane, 
                "Validación de Audio", 
                invalidCount > 0 ? JOptionPane.WARNING_MESSAGE : JOptionPane.INFORMATION_MESSAGE);
    }

    /**
     * Auto-convert audio files to the correct format (Mono, 11025/22050 Hz, 16-bit PCM).
     */
    private void convertAudioFiles() {
        // Ask user to select a mod
        Mod mod = RedguardModManager.showModSelectionDialog(window, 
                "Elige un mod para convertir sus archivos de audio.",
                "Convertir Audio");
        if (mod == null) return;
        
        // Get the RTX_Audio folder path
        File audioFolder = RedguardModManager.getModPath(mod).resolve(RedguardModManager.RTX_AUDIO_FOLDER).toFile();
        
        if (!audioFolder.exists() || !audioFolder.isDirectory()) {
            ModManagerUtils.showWarning(window, "La carpeta RTX_Audio no existe en este mod.");
            return;
        }
        
        File[] audioFiles = audioFolder.listFiles((dir, name) -> name.toLowerCase().endsWith(".wav"));
        
        if (audioFiles == null || audioFiles.length == 0) {
            ModManagerUtils.showWarning(window, "No se encontraron archivos .wav en la carpeta RTX_Audio.");
            return;
        }
        
        // Confirm conversion
        int result = JOptionPane.showConfirmDialog(window,
                String.format("Se convertirán %d archivos de audio al formato correcto:\n" +
                        "- Mono (1 canal)\n" +
                        "- 22050 Hz (o mantener 11025 Hz si ya está)\n" +
                        "- Signed 16-bit PCM\n\n" +
                        "Los archivos originales se respaldarán como _original.wav\n\n" +
                        "¿Continuar?", audioFiles.length),
                "Confirmar Conversión",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.QUESTION_MESSAGE);
        
        if (result != JOptionPane.YES_OPTION) {
            return;
        }
        
        StringBuilder report = new StringBuilder();
        report.append("=== CONVERSIÓN DE ARCHIVOS DE AUDIO ===\n\n");
        
        int convertedCount = 0;
        int skippedCount = 0;
        int errorCount = 0;
        
        for (File audioFile : audioFiles) {
            String filename = audioFile.getName();
            
            try {
                AudioInputStream originalStream = AudioSystem.getAudioInputStream(audioFile);
                AudioFormat originalFormat = originalStream.getFormat();
                
                float originalSampleRate = originalFormat.getSampleRate();
                int originalChannels = originalFormat.getChannels();
                int originalBitDepth = originalFormat.getSampleSizeInBits();
                
                // Check if already in correct format
                boolean needsConversion = false;
                float targetSampleRate = originalSampleRate;
                
                // Determine target sample rate
                if (originalSampleRate != 11025.0f && originalSampleRate != 22050.0f) {
                    needsConversion = true;
                    // Choose 22050 Hz for better quality, unless already 11025
                    targetSampleRate = (originalSampleRate <= 11025.0f) ? 11025.0f : 22050.0f;
                }
                
                if (originalChannels != 1) {
                    needsConversion = true;
                }
                
                if (originalBitDepth != 16) {
                    needsConversion = true;
                }
                
                if (!needsConversion) {
                    report.append(String.format("⏭️ %s - Ya está en formato correcto\n", filename));
                    skippedCount++;
                    originalStream.close();
                    continue;
                }
                
                // Backup original file
                File backupFile = new File(audioFile.getParent(), 
                        filename.substring(0, filename.lastIndexOf(".")) + "_original.wav");
                if (!backupFile.exists()) {
                    java.nio.file.Files.copy(audioFile.toPath(), backupFile.toPath());
                }
                
                // Create target format (Signed 16-bit PCM, Mono, target sample rate)
                AudioFormat targetFormat = new AudioFormat(
                        AudioFormat.Encoding.PCM_SIGNED,
                        targetSampleRate,
                        16,
                        1,
                        2, // frameSize for 16-bit mono
                        targetSampleRate,
                        false // little endian
                );
                
                // Convert the audio
                AudioInputStream convertedStream = originalStream;
                
                // Step 1: Convert to mono if needed
                if (originalChannels > 1) {
                    AudioFormat monoFormat = new AudioFormat(
                            originalFormat.getEncoding(),
                            originalFormat.getSampleRate(),
                            originalFormat.getSampleSizeInBits(),
                            1, // mono
                            originalFormat.getFrameSize() / originalChannels,
                            originalFormat.getFrameRate(),
                            originalFormat.isBigEndian()
                    );
                    
                    // Mix stereo to mono by averaging channels
                    byte[] buffer = new byte[(int)(originalStream.getFrameLength() * originalFormat.getFrameSize())];
                    originalStream.read(buffer);
                    originalStream.close();
                    
                    int bytesPerSample = originalFormat.getSampleSizeInBits() / 8;
                    int monoBufferSize = buffer.length / originalChannels;
                    byte[] monoBuffer = new byte[monoBufferSize];
                    
                    for (int i = 0; i < buffer.length; i += originalFormat.getFrameSize()) {
                        // Average all channels for each sample
                        int sum = 0;
                        for (int ch = 0; ch < originalChannels; ch++) {
                            int sampleIndex = i + (ch * bytesPerSample);
                            if (bytesPerSample == 2) {
                                // 16-bit sample
                                int sample = (buffer[sampleIndex] & 0xFF) | (buffer[sampleIndex + 1] << 8);
                                sum += sample;
                            }
                        }
                        int avg = sum / originalChannels;
                        int outIndex = (i / originalChannels);
                        monoBuffer[outIndex] = (byte)(avg & 0xFF);
                        monoBuffer[outIndex + 1] = (byte)((avg >> 8) & 0xFF);
                    }
                    
                    convertedStream = new AudioInputStream(
                            new ByteArrayInputStream(monoBuffer),
                            monoFormat,
                            monoBuffer.length / monoFormat.getFrameSize()
                    );
                } else {
                    // Reset stream for next conversion
                    originalStream.close();
                    convertedStream = AudioSystem.getAudioInputStream(audioFile);
                }
                
                // Step 2: Resample to target sample rate if needed
                AudioInputStream finalStream = convertedStream;
                AudioFormat currentFormat = convertedStream.getFormat();
                
                if (currentFormat.getSampleRate() != targetSampleRate) {
                    // Need to resample - read all audio data
                    byte[] audioData = new byte[(int)(convertedStream.getFrameLength() * currentFormat.getFrameSize())];
                    convertedStream.read(audioData);
                    convertedStream.close();
                    
                    // Perform resampling
                    byte[] resampledData = resampleAudio(audioData, currentFormat.getSampleRate(), targetSampleRate);
                    
                    // Create new stream with resampled data
                    AudioFormat resampledFormat = new AudioFormat(
                            AudioFormat.Encoding.PCM_SIGNED,
                            targetSampleRate,
                            16,
                            1,
                            2,
                            targetSampleRate,
                            false
                    );
                    
                    finalStream = new AudioInputStream(
                            new ByteArrayInputStream(resampledData),
                            resampledFormat,
                            resampledData.length / resampledFormat.getFrameSize()
                    );
                } else if (currentFormat.getSampleSizeInBits() != 16 || currentFormat.getChannels() != 1) {
                    // Convert format without resampling
                    if (AudioSystem.isConversionSupported(targetFormat, currentFormat)) {
                        finalStream = AudioSystem.getAudioInputStream(targetFormat, convertedStream);
                    }
                }
                
                // Write to file
                AudioSystem.write(finalStream, AudioFileFormat.Type.WAVE, audioFile);
                
                report.append(String.format("✅ %s\n", filename));
                report.append(String.format("   %.0f Hz, %s, %d-bit → %.0f Hz, Mono, 16-bit\n",
                        originalSampleRate,
                        originalChannels == 1 ? "Mono" : "Stereo",
                        originalBitDepth,
                        targetSampleRate));
                
                // Calculate and show duration (preserved after resampling)
                double duration = finalStream.getFrameLength() / targetSampleRate;
                report.append(String.format("   Duración: %.2f segundos\n\n", duration));
                
                convertedCount++;
                finalStream.close();
                
            } catch (Exception e) {
                report.append(String.format("❌ %s\n", filename));
                report.append(String.format("   Error: %s\n\n", e.getMessage()));
                errorCount++;
                logger.warning("Error converting audio file " + filename + ": " + e.getMessage());
            }
        }
        
        report.append("==================\n");
        report.append(String.format("Total: %d archivos\n", audioFiles.length));
        report.append(String.format("✅ Convertidos: %d\n", convertedCount));
        report.append(String.format("⏭️ Ya correctos: %d\n", skippedCount));
        report.append(String.format("❌ Errores: %d\n", errorCount));
        
        if (convertedCount > 0) {
            report.append("\n💾 Los archivos originales se guardaron como *_original.wav\n");
        }
        
        // Show in dialog
        JTextArea textArea = new JTextArea(report.toString());
        textArea.setEditable(false);
        textArea.setFont(new java.awt.Font("Courier New", java.awt.Font.PLAIN, 11));
        
        JScrollPane scrollPane = new JScrollPane(textArea);
        scrollPane.setPreferredSize(new Dimension(600, 400));
        
        JOptionPane.showMessageDialog(window, scrollPane, 
                "Conversión de Audio Completada", 
                errorCount > 0 ? JOptionPane.WARNING_MESSAGE : JOptionPane.INFORMATION_MESSAGE);
    }

    /**
     * Resample audio data from one sample rate to another using linear interpolation.
     * This preserves the duration and pitch of the audio.
     */
    private byte[] resampleAudio(byte[] inputData, float fromRate, float toRate) {
        // Calculate the resampling ratio
        double ratio = toRate / fromRate;
        
        // Convert bytes to 16-bit samples
        int numInputSamples = inputData.length / 2;
        short[] inputSamples = new short[numInputSamples];
        for (int i = 0; i < numInputSamples; i++) {
            inputSamples[i] = (short)((inputData[i * 2] & 0xFF) | (inputData[i * 2 + 1] << 8));
        }
        
        // Calculate output size
        int numOutputSamples = (int)(numInputSamples * ratio);
        short[] outputSamples = new short[numOutputSamples];
        
        // Perform linear interpolation resampling
        for (int i = 0; i < numOutputSamples; i++) {
            // Calculate the corresponding position in the input
            double inputPos = i / ratio;
            int inputIndex = (int)inputPos;
            double fraction = inputPos - inputIndex;
            
            // Get the two surrounding samples
            short sample1 = inputSamples[inputIndex];
            short sample2 = (inputIndex + 1 < numInputSamples) ? inputSamples[inputIndex + 1] : sample1;
            
            // Linear interpolation
            outputSamples[i] = (short)(sample1 + fraction * (sample2 - sample1));
        }
        
        // Convert back to bytes
        byte[] outputData = new byte[numOutputSamples * 2];
        for (int i = 0; i < numOutputSamples; i++) {
            outputData[i * 2] = (byte)(outputSamples[i] & 0xFF);
            outputData[i * 2 + 1] = (byte)((outputSamples[i] >> 8) & 0xFF);
        }
        
        return outputData;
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
 * Obtener el nombre descriptivo de la carpeta basado en el código de audio (solo Brennan).
 */
private String getConversationFolderName(String label) {
    if (label.length() < 2) {
        return label;
    }
    
    char firstChar = label.charAt(0);
    char secondChar = label.charAt(1);
    char thirdChar = label.length() > 2 ? label.charAt(2) : ' ';
    
    // Procesar según el NPC
    if (Character.toLowerCase(firstChar) == 'b') {
        return getBrennanFolderName(label);
    } else if (Character.toLowerCase(firstChar) == 'k') {
        return getKrisandraFolderName(label);
    } else {
        return String.format("%s - Diálogos", String.valueOf(firstChar).toUpperCase());
    }
}
private String getBrennanFolderName(String label) {
    if (label.length() < 3) return "Brennan - Diálogos";
    
    char secondChar = label.charAt(1);
    char thirdChar = label.charAt(2);
    
    // Caso especial: cuando la segunda letra es 'o', usar la tercera letra
    if (Character.toLowerCase(secondChar) == 'o') {
        return getBrennanThirdCharTopic(thirdChar);
    }
    
    String topicName = getBrennanTopic(secondChar);
    
    if (!topicName.isEmpty() && !topicName.equals("Desconocido")) {
        return String.format("Brennan - %s", topicName);
    } else {
        return "Brennan - Diálogos";
    }
}

private String getBrennanThirdCharTopic(char thirdChar) {
    switch (Character.toLowerCase(thirdChar)) {
        case 'c': return "Stros M'Kai";
        // Agregar más temas con patrón 'boXX' según se descubran
        case 'a': return "Tema A";
        case 'b': return "Tema B"; 
        case 'd': return "Tema D";
        default: return "Otros Temas";
    }
}

private String getKrisandraFolderName(String label) {
    if (label.length() < 3) return "Krisandra - Diálogos";
    
    char secondChar = label.charAt(1);
    char thirdChar = label.charAt(2);
    
    // Caso especial: cuando la segunda letra es 'o', usar la tercera letra
    if (Character.toLowerCase(secondChar) == 'o') {
        return getKrisandraThirdCharTopic(thirdChar);
    }
    
    String topicName = getKrisandraTopic(secondChar);
    
    if (!topicName.isEmpty() && !topicName.equals("Desconocido")) {
        return String.format("Krisandra - %s", topicName);
    } else {
        return "Krisandra - Diálogos";
    }
}

/**
 * Temas específicos de Krisandra.
 */
private String getKrisandraTopic(char topicChar) {
    switch (Character.toLowerCase(topicChar)) {
        case 's': return "Sentinel";
        case 't': return "Trouble from Locals";
        case 'n': return "New in Town";
        case 'f': return "Former Owner";
        case 'i': return "Iszara";
        case 'm': return "Stros M'Kai"; // m de M'Kai
        case 'r': return "Restless League";
        case 'd': return "Destruction of League";
        case 'g': return "Richton"; // g de Governor
        case 'e': return "Tiber Septim"; // e de Emperor
        case 'v': return "Empire's Victory"; // v de Victory
        case 'b': return "Baron Volag";
        case 'u': return "Smuggler's Den"; // u de Underground?
        case 'o': return "Forebears";
        case 'c': return "Incident in Old Quarter"; // c de Crowns?
        case 'w': return "War in Sentinel";
        case 'l': return "Lakene";
        case 'a': return "Flask of Lillandril";
        case 'p': return "Silver Ship"; // p de Ship
        case 'x': return "Map to Flask"; // x marca el tesoro
        case 'k': return "Soldiers Dead"; // k de killed
        case 'h': return "Soldiers Searching House"; // h de house
        case 'y': return "Bye";
        case '1': case '2': case '3': case '4': case '5': 
            return "Diálogo " + topicChar;
        default: return "Desconocido";
    }
}

/**
 * Temas cuando la segunda letra es 'o' para Krisandra.
 */
private String getKrisandraThirdCharTopic(char thirdChar) {
    switch (Character.toLowerCase(thirdChar)) {
        // Agregar más temas con patrón 'koXX' según se descubran
        case 'a': return "Tema A";
        case 'b': return "Tema B"; 
        case 'c': return "Tema C";
        case 'd': return "Tema D";
        default: return "Otros Temas";
    }
}
/**
 * Temas específicos de Brennan.
 */
private String getBrennanTopic(char topicChar) {
    switch (Character.toLowerCase(topicChar)) {
        case 'i': return "Iszara";
        case 'l': return "League";
        case 's': return "Stros M'Kai";
        case 'd': return "Draggin Tale";
        case 'e': return "Empire";
        case 'r': return "Pirate Haven";
        case 'g': return "Gremlin";
        case 'n': return "Saludo";
        case 'h': return "Saludo";
        case 'f': return "Favis";
        case 't': return "Torch";
        case 'o': return "Compass";
        case 'a': return "Bye";
        case '1': case '2': case '3': case '4': case '5': 
            return "Diálogo " + topicChar;
        default: return "Desconocido";
    }
}

/**
 * Mostrar todos los temas conocidos para Brennan.
 */
private void showBrennanTopics() {
    StringBuilder topicsInfo = new StringBuilder();
    topicsInfo.append("🎭 Temas de conversación de BRENNAN:\n\n");
    
    // Temas principales de Brennan
    String[] brennanTopics = {
        "i - Iszara",
        "l - League", 
        "s - Stros M'Kai",
        "d - Draggin Tale",
        "e - Empire",
        "r - Pirate Haven",
        "g - Gremlin",
        "f - Favis",
        "t - Torch", 
        "o - Compass",
        "a - Bye",
        "n - Saludo",
        "h - Saludo"
    };
    
    for (String topic : brennanTopics) {
        topicsInfo.append("• ").append(topic).append("\n");
    }
    
    topicsInfo.append("\n🎙️ Ejemplos de organización:\n");
    topicsInfo.append("• bia, bib → Brennan - Iszara\n");
    topicsInfo.append("• bla, blb → Brennan - League\n");
    topicsInfo.append("• bna, bnb → Brennan - Diálogos\n");
    topicsInfo.append("• bh3a, bh3c → Brennan - Diálogos\n");
    
    JOptionPane.showMessageDialog(window, topicsInfo.toString(), 
            "Temas de Brennan", JOptionPane.INFORMATION_MESSAGE);
}
}