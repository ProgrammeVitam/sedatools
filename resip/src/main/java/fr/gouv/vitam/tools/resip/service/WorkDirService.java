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
package fr.gouv.vitam.tools.resip.service;

import fr.gouv.vitam.tools.resip.utils.ResipException;
import fr.gouv.vitam.tools.sedalib.utils.SEDALibProgressLogger;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import static fr.gouv.vitam.tools.sedalib.utils.SEDALibProgressLogger.GLOBAL;
import static fr.gouv.vitam.tools.sedalib.utils.SEDALibProgressLogger.OBJECTS_GROUP;
import static fr.gouv.vitam.tools.sedalib.utils.SEDALibProgressLogger.STEP;
import static fr.gouv.vitam.tools.sedalib.utils.SEDALibProgressLogger.doProgressLog;
import static fr.gouv.vitam.tools.sedalib.utils.SEDALibProgressLogger.doProgressLogIfStep;

/**
 * Cleans the work directory, where ReSIP extracts the files it imports, expands and compacts.
 */
public final class WorkDirService {

    private WorkDirService() {}

    /**
     * Deletes a file or a directory with all its content.
     *
     * @param file the file or directory
     * @param spl  the progress logger, or null
     * @return the number of deleted files, directories excluded
     * @throws InterruptedException if the deletion is interrupted
     */
    public static int deleteRecursively(File file, SEDALibProgressLogger spl) throws InterruptedException {
        return deleteRecursively(file, spl, 0);
    }

    private static int deleteRecursively(File file, SEDALibProgressLogger spl, int deletedCount)
        throws InterruptedException {
        // a link is deleted, not followed: its target may be out of the work directory
        if (file.isDirectory() && !Files.isSymbolicLink(file.toPath())) {
            File[] children = file.listFiles();
            if (children != null) for (File child : children) deletedCount = deleteRecursively(
                child,
                spl,
                deletedCount
            );
            file.delete(); //NOSONAR use the quickest method
        } else {
            file.delete(); //NOSONAR use the quickest method
            deletedCount++;
            doProgressLogIfStep(spl, OBJECTS_GROUP, deletedCount, deletedCount + " fichiers effacés");
        }
        return deletedCount;
    }

    /**
     * Finds the temporary directories of the work directory which can be imported again, all but
     * the ones of compacting and decompacting operations (see
     * {@link CompactService#tmpSubDirOf}).
     *
     * @param workDir the work directory
     * @return the temporary directories, the most recently modified first
     */
    public static List<File> findReimportableTmpDirs(String workDir) {
        List<File> tmpDirs = new ArrayList<>();
        File[] files = new File(workDir).listFiles();
        if (files != null) for (File f : files) {
            String name = f.getName();
            if (
                f.isDirectory() &&
                name.endsWith("-tmpdir") &&
                !name.startsWith("Compact-") &&
                !name.startsWith("DeCompact-")
            ) tmpDirs.add(f);
        }
        tmpDirs.sort(Comparator.comparingLong(File::lastModified).reversed());
        return tmpDirs;
    }

    private static boolean isTmpDir(File file) {
        return file.isDirectory() && file.getName().endsWith("-tmpdir");
    }

    /**
     * Finds the sessions of the work directory a cleaning breaks: the ones saved in a temporary
     * directory, and the ones holding paths in a temporary directory, mainly the ones of their
     * binaries which would be lost.
     *
     * @param workDir the work directory
     * @return the sessions, the most recently modified first
     */
    public static List<File> findSessionsUsingTmpDirs(String workDir) {
        List<File> sessions = new ArrayList<>();
        for (SessionInfo info : describeSessions(workDir)) if (
            info.getUsedTmpDirs().stream().anyMatch(File::isDirectory)
        ) sessions.add(info.getFile());
        return sessions;
    }

    /**
     * Describes the sessions of the work directory and of its direct subdirectories.
     *
     * @param workDir the work directory
     * @return the descriptions, the most recently modified session first
     */
    public static List<SessionInfo> describeSessions(String workDir) {
        Path workDirPath = normalized(workDir);
        List<SessionInfo> infos = new ArrayList<>();
        for (File session : SessionService.findSessions(workDir)) infos.add(describe(session, workDirPath));
        return infos;
    }

    private static SessionInfo describe(File session, Path workDir) {
        Set<File> usedTmpDirs = new TreeSet<>();
        addTmpDirOf(normalized(session.getPath()), workDir, usedTmpDirs);
        try {
            SessionService.SessionContent content = SessionService.readContent(session.getPath());
            int missingBinaryCount = 0;
            for (String onDiskPath : content.binaryOnDiskPaths()) {
                Path path = normalized(onDiskPath);
                if ((path == null) || !Files.isReadable(path)) missingBinaryCount++;
                addTmpDirOf(path, workDir, usedTmpDirs);
            }
            // the other paths are not binaries, but their temporary directories are kept too
            for (String onDiskPath : content.otherOnDiskPaths()) addTmpDirOf(
                normalized(onDiskPath),
                workDir,
                usedTmpDirs
            );
            return new SessionInfo(
                session,
                content.sedaVersion(),
                missingBinaryCount,
                new ArrayList<>(usedTmpDirs),
                null
            );
        } catch (ResipException e) {
            return new SessionInfo(session, null, 0, new ArrayList<>(usedTmpDirs), e.getMessage());
        }
    }

    // adds the temporary directory of the work directory a path is in, if any
    private static void addTmpDirOf(Path path, Path workDir, Set<File> tmpDirs) {
        if ((path == null) || (workDir == null) || !path.startsWith(workDir) || path.equals(workDir)) return;
        Path first = workDir.relativize(path).getName(0);
        if (first.toString().endsWith("-tmpdir")) tmpDirs.add(workDir.resolve(first).toFile());
    }

    /**
     * What a deletion of sessions did.
     *
     * @param deletedTmpDirs     the deleted temporary directories
     * @param unreadableSessions the unreadable sessions of the work directory, kept, which prevented
     *                           the deletion of any temporary directory, as the ones they use are
     *                           unknown
     */
    public record SessionsDeletion(List<File> deletedTmpDirs, List<File> unreadableSessions) {}

    /**
     * Deletes sessions of the work directory and, if asked, the temporary directories only they use:
     * the ones no other session of the work directory and no path in use needs. When another session
     * of the work directory can't be read, the temporary directories it uses are unknown and none is
     * deleted. The sessions saved out of the work directory are not known.
     *
     * @param workDir     the work directory
     * @param sessions    the session files to delete
     * @param withTmpDirs true to also delete the temporary directories only these sessions use
     * @param pathsInUse  the paths of the files used elsewhere, such as the ones of the opened work,
     *                    whose temporary directories are kept
     * @param spl         the progress logger, or null
     * @return what the deletion did
     * @throws ResipException       if a session file can't be deleted
     * @throws InterruptedException if the deletion is interrupted
     */
    public static SessionsDeletion deleteSessions(
        String workDir,
        List<File> sessions,
        boolean withTmpDirs,
        Collection<String> pathsInUse,
        SEDALibProgressLogger spl
    ) throws ResipException, InterruptedException {
        Path workDirPath = normalized(workDir);
        Set<File> deletedSessions = new HashSet<>();
        for (File session : sessions) deletedSessions.add(session.getAbsoluteFile());
        Set<File> candidates = new TreeSet<>();
        Set<File> kept = new HashSet<>();
        List<File> unreadableSessions = new ArrayList<>();
        for (SessionInfo info : describeSessions(workDir)) {
            if (deletedSessions.contains(info.getFile().getAbsoluteFile())) candidates.addAll(info.getUsedTmpDirs());
            else {
                kept.addAll(info.getUsedTmpDirs());
                // an unreadable session deleted too needs nothing anymore
                if (info.getError() != null) unreadableSessions.add(info.getFile());
            }
        }
        for (String path : pathsInUse) addTmpDirOf(normalized(path), workDirPath, kept);

        for (File session : sessions) {
            try {
                Files.deleteIfExists(session.toPath());
            } catch (IOException e) {
                throw new ResipException("Impossible de supprimer la session [" + session + "]", e);
            }
            doProgressLog(spl, STEP, "Session supprimée: " + session, null);
        }
        List<File> deletedTmpDirs = new ArrayList<>();
        if (!withTmpDirs) return new SessionsDeletion(deletedTmpDirs, List.of());
        if (!unreadableSessions.isEmpty()) {
            doProgressLog(
                spl,
                STEP,
                "Aucun répertoire temporaire supprimé, des sessions illisibles peuvent les utiliser: " +
                unreadableSessions,
                null
            );
            return new SessionsDeletion(deletedTmpDirs, unreadableSessions);
        }
        for (File tmpDir : candidates) {
            if (kept.contains(tmpDir) || !tmpDir.isDirectory()) continue;
            deleteRecursively(tmpDir, spl);
            if (tmpDir.exists()) {
                doProgressLog(spl, STEP, "Répertoire temporaire partiellement supprimé: " + tmpDir, null);
                continue;
            }
            doProgressLog(spl, STEP, "Répertoire temporaire supprimé: " + tmpDir, null);
            deletedTmpDirs.add(tmpDir);
        }
        return new SessionsDeletion(deletedTmpDirs, unreadableSessions);
    }

    private static Path normalized(String path) {
        try {
            return Paths.get(path).toAbsolutePath().normalize();
        } catch (InvalidPathException e) {
            return null;
        }
    }

    /**
     * Deletes the temporary directories of the work directory, the ones named "*-tmpdir".
     *
     * @param workDir the work directory
     * @param spl     the progress logger, or null
     * @return the number of deleted files
     * @throws InterruptedException if the cleaning is interrupted
     */
    public static int cleanTmpDirs(String workDir, SEDALibProgressLogger spl) throws InterruptedException {
        doProgressLog(spl, GLOBAL, "Nettoyage du répertoire: " + workDir, null);
        int total = 0;
        File[] files = new File(workDir).listFiles();
        if (files != null) for (File f : files) {
            if (isTmpDir(f)) {
                doProgressLog(spl, STEP, "  - Sous-répertoire pris en compte: " + f, null);
                int deleted = deleteRecursively(f, spl);
                doProgressLog(spl, STEP, "    Terminé, " + deleted + " effacés", null);
                total += deleted;
            }
        }
        return total;
    }
}
