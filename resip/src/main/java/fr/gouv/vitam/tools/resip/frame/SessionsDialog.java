/**
 * Copyright French Prime minister Office/SGMAP/DINSIC/Vitam Program (2019-2022)
 * and the signatories of the "VITAM - Accord du Contributeur" agreement.
 *
 * contact@programmevitam.fr
 *
 * This software is a computer program whose purpose is to provide
 * tools for construction and manipulation of SIP (Submission
 * Information Package) conform to the SEDA (Standard d’Échange
 * de données pour l’Archivage) standard.
 *
 * This software is governed by the CeCILL-C license under French law and
 * abiding by the rules of distribution of free software.  You can  use,
 * modify and/ or redistribute the software under the terms of the CeCILL-C
 * license as circulated by CEA, CNRS and INRIA at the following URL
 * "http://www.cecill.info".
 *
 * As a counterpart to the access to the source code and  rights to copy,
 * modify and redistribute granted by the license, users are provided only
 * with a limited warranty  and the software's author,  the holder of the
 * economic rights,  and the successive licensors  have only  limited
 * liability.
 *
 * In this respect, the user's attention is drawn to the risks associated
 * with loading,  using,  modifying and/or developing or reproducing the
 * software by the user in light of its specific status of free software,
 * that may mean  that it is complicated to manipulate,  and  that  also
 * therefore means  that it is reserved for developers  and  experienced
 * professionals having in-depth computer knowledge. Users are therefore
 * encouraged to load and test the software's suitability as regards their
 * requirements in conditions enabling the security of their systems and/or
 * data to be ensured and,  more generally, to use and operate it in the
 * same conditions as regards security.
 *
 * The fact that you are presently reading this means that you have had
 * knowledge of the CeCILL-C license and that you accept its terms.
 */
package fr.gouv.vitam.tools.resip.frame;

import fr.gouv.vitam.tools.resip.parameters.CreationContext;
import fr.gouv.vitam.tools.resip.parameters.Preferences;
import fr.gouv.vitam.tools.resip.service.SessionInfo;
import fr.gouv.vitam.tools.resip.service.WorkDirService;
import fr.gouv.vitam.tools.resip.utils.ResipLogger;
import fr.gouv.vitam.tools.sedalib.utils.SEDALibProgressLogger;

import javax.swing.*;
import javax.swing.table.AbstractTableModel;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.concurrent.ExecutionException;

import static fr.gouv.vitam.tools.resip.app.ResipGraphicApp.OK_DIALOG;
import static fr.gouv.vitam.tools.resip.app.ResipGraphicApp.listedItems;
import static fr.gouv.vitam.tools.resip.utils.ResipLogger.getGlobalLogger;

/**
 * The class SessionsDialog.
 * <p>
 * Class for the management of the sessions saved in the work directory: they are listed with what
 * they need, and can be loaded or deleted. The sessions are read and deleted out of the event
 * dispatch thread, as they may be big.
 */
public class SessionsDialog extends JDialog {

    private static final String[] COLUMNS = {
        "Session",
        "Modifiée le",
        "Version SEDA",
        "Binaires",
        "Répertoires temporaires utilisés",
    };

    private final JFrame owner;
    private final String workDir;
    private final File openedSession;
    private final Collection<String> pathsInUse;

    private final SessionsTableModel tableModel;
    private final JTable table;
    private final JCheckBox withTmpDirsCheckBox;
    private final JButton loadButton;
    private final JButton deleteButton;
    private final JButton closeButton;
    private final JProgressBar progressBar;

    /**
     * The running reading of the sessions, null if none.
     */
    private transient SwingWorker<List<SessionInfo>, Void> refreshWorker;

    /**
     * True while sessions are deleted, the dialog can't be closed then.
     */
    private boolean deleting;

    /**
     * The session to load, null if none.
     */
    private File sessionToLoad;

    // Dialog test context

    /**
     * The entry point of dialog test.
     *
     * @param args the input arguments
     * @throws ClassNotFoundException          the class not found exception
     * @throws UnsupportedLookAndFeelException the unsupported look and feel exception
     * @throws InstantiationException          the instantiation exception
     * @throws IllegalAccessException          the illegal access exception
     * @throws NoSuchMethodException           the no such method exception
     * @throws InvocationTargetException       the invocation target exception
     */
    public static void main(String[] args)
        throws ClassNotFoundException, UnsupportedLookAndFeelException, InstantiationException, IllegalAccessException, NoSuchMethodException, InvocationTargetException {
        TestDialogWindow window = new TestDialogWindow(SessionsDialog.class);
    }

    /**
     * Instantiates a new SessionsDialog for test.
     *
     * @param owner the owner
     */
    public SessionsDialog(JFrame owner) {
        this(owner, new CreationContext(Preferences.getInstance()).getWorkDir(), null, List.of());
    }

    /**
     * Create the dialog.
     *
     * @param owner         the owner
     * @param workDir       the work directory
     * @param openedSession the session file of the opened work, which can't be deleted, or null
     * @param pathsInUse    the paths of the files of the opened work, whose temporary directories
     *                      are kept
     */
    public SessionsDialog(JFrame owner, String workDir, File openedSession, Collection<String> pathsInUse) {
        super(owner, "Gestion des sessions", true);
        this.owner = owner;
        this.workDir = workDir;
        this.openedSession = openedSession == null ? null : openedSession.getAbsoluteFile();
        this.pathsInUse = pathsInUse;
        this.sessionToLoad = null;

        setPreferredSize(new Dimension(1000, 400));
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        addWindowListener(
            new WindowAdapter() {
                @Override
                public void windowClosing(WindowEvent e) {
                    close();
                }
            }
        );
        Container contentPane = getContentPane();
        contentPane.setLayout(new BorderLayout(5, 5));

        JLabel workDirLabel = new JLabel("Sessions du répertoire de travail " + workDir);
        workDirLabel.setBorder(BorderFactory.createEmptyBorder(5, 5, 0, 5));
        contentPane.add(workDirLabel, BorderLayout.NORTH);

        tableModel = new SessionsTableModel();
        table = new JTable(tableModel);
        table.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        table.getColumnModel().getColumn(0).setPreferredWidth(300);
        table.getColumnModel().getColumn(1).setPreferredWidth(120);
        table.getColumnModel().getColumn(2).setPreferredWidth(80);
        table.getColumnModel().getColumn(3).setPreferredWidth(100);
        table.getColumnModel().getColumn(4).setPreferredWidth(400);
        contentPane.add(new JScrollPane(table), BorderLayout.CENTER);

        JPanel southPanel = new JPanel(new BorderLayout());
        progressBar = new JProgressBar();
        progressBar.setStringPainted(true);
        progressBar.setVisible(false);
        southPanel.add(progressBar, BorderLayout.NORTH);
        JPanel actionPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        withTmpDirsCheckBox = new JCheckBox(
            "Supprimer aussi les répertoires temporaires utilisés uniquement par ces sessions"
        );
        withTmpDirsCheckBox.setToolTipText(
            "Un répertoire temporaire utilisé par une autre session du répertoire de travail, ou par le travail " +
            "ouvert, est conservé. Aucun n'est supprimé si une autre session du répertoire de travail est " +
            "illisible. Les sessions sauvegardées ailleurs ne sont pas connues."
        );
        actionPanel.add(withTmpDirsCheckBox);
        loadButton = new JButton("Charger");
        loadButton.addActionListener(arg -> buttonLoad());
        actionPanel.add(loadButton);
        deleteButton = new JButton("Supprimer");
        deleteButton.addActionListener(arg -> buttonDelete());
        actionPanel.add(deleteButton);
        closeButton = new JButton("Fermer");
        closeButton.addActionListener(arg -> close());
        actionPanel.add(closeButton);
        southPanel.add(actionPanel, BorderLayout.CENTER);
        contentPane.add(southPanel, BorderLayout.SOUTH);

        refresh();
        pack();
        setLocationRelativeTo(owner);
    }

    /**
     * Gets the session to load, chosen with the "Charger" button.
     *
     * @return the session file, or null if none
     */
    public File getSessionToLoad() {
        return sessionToLoad;
    }

    // reads the sessions in the background, the table is updated when it's done
    private void refresh() {
        setBusy("Lecture des sessions du répertoire de travail...");
        refreshWorker = new SwingWorker<>() {
            @Override
            protected List<SessionInfo> doInBackground() {
                return WorkDirService.describeSessions(workDir);
            }

            @Override
            protected void done() {
                if (isCancelled()) return;
                refreshWorker = null;
                setIdle();
                try {
                    tableModel.setInfos(get());
                } catch (ExecutionException e) {
                    showError("Erreur de lecture des sessions", e.getCause());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        };
        refreshWorker.execute();
    }

    private void setBusy(String message) {
        setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        progressBar.setIndeterminate(true);
        progressBar.setString(message);
        progressBar.setVisible(true);
        table.setEnabled(false);
        withTmpDirsCheckBox.setEnabled(false);
        loadButton.setEnabled(false);
        deleteButton.setEnabled(false);
        closeButton.setEnabled(!deleting);
    }

    private void setIdle() {
        setCursor(Cursor.getDefaultCursor());
        progressBar.setIndeterminate(false);
        progressBar.setVisible(false);
        table.setEnabled(true);
        withTmpDirsCheckBox.setEnabled(true);
        loadButton.setEnabled(true);
        deleteButton.setEnabled(true);
        closeButton.setEnabled(true);
    }

    // a deletion goes on until its end, a reading is useless once closed
    private void close() {
        if (deleting) return;
        if (refreshWorker != null) {
            refreshWorker.cancel(true);
            refreshWorker = null;
            setIdle();
        }
        setVisible(false);
    }

    private void showError(String message, Throwable e) {
        UserInteractionDialog.getUserAnswer(
            owner,
            message + "\n" + errorDetails(e),
            "Erreur",
            UserInteractionDialog.ERROR_DIALOG,
            null
        );
        getGlobalLogger().log(ResipLogger.ERROR, "resip: " + message, e);
    }

    /**
     * Describes an error of a background treatment for the user, an {@link Error} such as an
     * {@link OutOfMemoryError} with its type as its message alone is not explicit.
     *
     * @param e the error
     * @return the description
     */
    public static String errorDetails(Throwable e) {
        return e instanceof Error ? "-> " + e : ResipLogger.getMessagesStackString(e);
    }

    private List<File> selectedSessions() {
        List<File> sessions = new ArrayList<>();
        for (int row : table.getSelectedRows()) sessions.add(
            tableModel.getInfo(table.convertRowIndexToModel(row)).getFile()
        );
        return sessions;
    }

    // actions

    private void buttonLoad() {
        List<File> sessions = selectedSessions();
        if (sessions.size() != 1) {
            UserInteractionDialog.getUserAnswer(
                owner,
                "Sélectionnez une seule session à charger.",
                "Information",
                UserInteractionDialog.IMPORTANT_DIALOG,
                null
            );
            return;
        }
        sessionToLoad = sessions.get(0);
        setVisible(false);
    }

    private void buttonDelete() {
        List<File> sessions = selectedSessions();
        if (sessions.isEmpty()) return;
        if ((openedSession != null) && sessions.stream().anyMatch(this::isOpenedSession)) {
            UserInteractionDialog.getUserAnswer(
                owner,
                "La session [" + openedSession + "] est celle du travail ouvert,\nfermez-le avant de la supprimer.",
                "Information",
                UserInteractionDialog.IMPORTANT_DIALOG,
                null
            );
            return;
        }
        StringBuilder message = new StringBuilder("Vous allez supprimer définitivement ");
        message.append(sessions.size() == 1 ? "la session:\n" : "les " + sessions.size() + " sessions:\n");
        for (File session : sessions) message.append("  - ").append(session).append("\n");
        if (withTmpDirsCheckBox.isSelected()) {
            message.append(
                "ainsi que les répertoires temporaires qu'elles sont seules à utiliser parmi les sessions\n" +
                "du répertoire de travail. Les sessions enregistrées hors du répertoire de travail ne sont\n" +
                "pas prises en compte, les répertoires temporaires qu'elles utilisent peuvent être supprimés.\n"
            );
            List<String> unreadableSessions = unreadableSessionsOtherThan(sessions);
            if (!unreadableSessions.isEmpty()) message
                .append("Attention, aucun répertoire temporaire ne sera supprimé, car ces sessions illisibles\n")
                .append("peuvent en utiliser:\n")
                .append(listedItems(unreadableSessions));
        }
        message.append("Voulez-vous continuer?");
        if (
            UserInteractionDialog.getUserAnswer(
                owner,
                message.toString(),
                "Confirmation",
                UserInteractionDialog.WARNING_DIALOG,
                null
            ) !=
            OK_DIALOG
        ) return;
        boolean withTmpDirs = withTmpDirsCheckBox.isSelected();
        deleting = true;
        setBusy("Suppression des sessions...");
        // the progress of a long deletion, such as the number of deleted files, is shown in the progress bar
        SEDALibProgressLogger spl = new SEDALibProgressLogger(
            getGlobalLogger().getLogger(),
            SEDALibProgressLogger.OBJECTS_GROUP,
            (count, log) -> SwingUtilities.invokeLater(() -> progressBar.setString(log)),
            1000,
            2,
            SEDALibProgressLogger.OBJECTS_GROUP,
            1000
        );
        new SwingWorker<WorkDirService.SessionsDeletion, Void>() {
            @Override
            protected WorkDirService.SessionsDeletion doInBackground() throws Exception {
                return WorkDirService.deleteSessions(workDir, sessions, withTmpDirs, pathsInUse, spl);
            }

            @Override
            protected void done() {
                deleting = false;
                try {
                    WorkDirService.SessionsDeletion deletion = get();
                    for (File session : sessions) getGlobalLogger()
                        .log(ResipLogger.GLOBAL, "resip: session [" + session + "] supprimée", null);
                    for (File tmpDir : deletion.deletedTmpDirs()) getGlobalLogger()
                        .log(ResipLogger.GLOBAL, "resip: répertoire temporaire [" + tmpDir + "] supprimé", null);
                    if (!deletion.unreadableSessions().isEmpty()) warnAboutKeptTmpDirs(deletion.unreadableSessions());
                } catch (ExecutionException e) {
                    showError("Erreur de suppression", e.getCause());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                refresh();
            }
        }.execute();
    }

    // the unreadable sessions listed, but the given ones
    private List<String> unreadableSessionsOtherThan(List<File> sessions) {
        List<String> unreadableSessions = new ArrayList<>();
        for (int row = 0; row < tableModel.getRowCount(); row++) {
            SessionInfo info = tableModel.getInfo(row);
            if ((info.getError() != null) && !sessions.contains(info.getFile())) unreadableSessions.add(
                info.getFile().toString()
            );
        }
        return unreadableSessions;
    }

    private void warnAboutKeptTmpDirs(List<File> unreadableSessions) {
        List<String> names = new ArrayList<>();
        for (File session : unreadableSessions) names.add(session.toString());
        getGlobalLogger()
            .log(
                ResipLogger.GLOBAL,
                "resip: aucun répertoire temporaire supprimé, des sessions sont illisibles " + names,
                null
            );
        UserInteractionDialog.getUserAnswer(
            owner,
            "Les sessions sont supprimées, mais aucun répertoire temporaire ne l'est,\n" +
            "car ces sessions illisibles du répertoire de travail peuvent en utiliser:\n" +
            listedItems(names),
            "Information",
            UserInteractionDialog.IMPORTANT_DIALOG,
            "Supprimez ou réparez ces sessions pour pouvoir supprimer les répertoires temporaires."
        );
    }

    // the sessions, one per row
    // the opened session path is canonical while the listed ones are not: a link in the work directory path must not hide it
    private boolean isOpenedSession(File file) {
        if (openedSession == null) return false;
        try {
            return Files.isSameFile(file.toPath(), openedSession.toPath());
        } catch (IOException e) {
            return file.getAbsoluteFile().equals(openedSession);
        }
    }

    private class SessionsTableModel extends AbstractTableModel {

        private final SimpleDateFormat dateFormat = new SimpleDateFormat("dd/MM/yyyy HH:mm");
        private List<SessionInfo> infos = new ArrayList<>();

        void setInfos(List<SessionInfo> infos) {
            this.infos = infos;
            fireTableDataChanged();
        }

        SessionInfo getInfo(int row) {
            return infos.get(row);
        }

        @Override
        public int getRowCount() {
            return infos.size();
        }

        @Override
        public int getColumnCount() {
            return COLUMNS.length;
        }

        @Override
        public String getColumnName(int column) {
            return COLUMNS[column];
        }

        @Override
        public Object getValueAt(int row, int column) {
            SessionInfo info = infos.get(row);
            switch (column) {
                case 0:
                    String name = relativeToWorkDir(info.getFile());
                    return isOpenedSession(info.getFile()) ? name + " (ouverte)" : name;
                case 1:
                    return dateFormat.format(new Date(info.getFile().lastModified()));
                case 2:
                    return info.getSedaVersion() == null ? "illisible" : info.getSedaVersion().displayString();
                case 3:
                    if (info.getError() != null) return "";
                    return info.getMissingBinaryCount() == 0 ? "OK" : info.getMissingBinaryCount() + " manquant(s)";
                case 4:
                    List<String> tmpDirs = new ArrayList<>();
                    for (File tmpDir : info.getUsedTmpDirs()) tmpDirs.add(
                        tmpDir.getName() + (tmpDir.isDirectory() ? "" : " (effacé)")
                    );
                    return String.join(", ", tmpDirs);
                default:
                    return "";
            }
        }

        private String relativeToWorkDir(File file) {
            Path workDirPath = Paths.get(workDir).toAbsolutePath().normalize();
            Path path = file.toPath().toAbsolutePath().normalize();
            return path.startsWith(workDirPath) ? workDirPath.relativize(path).toString() : path.toString();
        }
    }
}
