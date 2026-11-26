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

import com.fasterxml.jackson.databind.ObjectMapper;
import fr.gouv.vitam.tools.resip.data.Work;
import fr.gouv.vitam.tools.resip.parameters.DIPImportContext;
import fr.gouv.vitam.tools.resip.parameters.DiskImportContext;
import fr.gouv.vitam.tools.resip.parameters.Preferences;
import fr.gouv.vitam.tools.resip.parameters.SIPImportContext;
import fr.gouv.vitam.tools.sedaschema.SedaVersion;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The cleaning of the work directory.
 */
class WorkDirServiceTest {

    @Test
    void deletesOnlyTheTemporaryDirectories(@TempDir Path workDir) throws Exception {
        Files.createDirectories(workDir.resolve("SIP.zip-tmpdir/content"));
        Files.writeString(workDir.resolve("SIP.zip-tmpdir/manifest.xml"), "m");
        Files.writeString(workDir.resolve("SIP.zip-tmpdir/content/file.txt"), "f");
        Files.createDirectories(workDir.resolve("kept"));
        Files.writeString(workDir.resolve("kept/file.txt"), "k");
        // a file named as a temporary directory is not one
        Files.writeString(workDir.resolve("file-tmpdir"), "t");

        int deleted = WorkDirService.cleanTmpDirs(workDir.toString(), null);

        assertThat(deleted).isEqualTo(2);
        assertThat(workDir.resolve("SIP.zip-tmpdir")).doesNotExist();
        assertThat(workDir.resolve("kept/file.txt")).exists();
        assertThat(workDir.resolve("file-tmpdir")).exists();
    }

    @Test
    void findsTheTemporaryDirectoriesWhichCanBeImportedAgain(@TempDir Path workDir) throws Exception {
        File older = Files.createDirectory(workDir.resolve("Sip.zip-tmpdir")).toFile();
        File newer = Files.createDirectory(workDir.resolve("Mail.pst-tmpdir")).toFile();
        older.setLastModified(newer.lastModified() - 10_000);
        Files.createDirectory(workDir.resolve("Compact-ID10-tmpdir"));
        Files.createDirectory(workDir.resolve("DeCompact-ID58-tmpdir"));
        Files.createDirectory(workDir.resolve("other"));
        Files.createFile(workDir.resolve("file-tmpdir"));

        assertThat(WorkDirService.findReimportableTmpDirs(workDir.toString())).containsExactly(newer, older);
    }

    @Test
    void findsTheSessionsACleaningBreaks(@TempDir Path workDir) throws Exception {
        ImportService importService = new ImportService(Preferences.getInstance(), ImportService.USE_AS_IS);
        Work fromSip = importService.importWork(
            new SIPImportContext("../sedalib/src/test/resources/PacketSamples/TestSip.zip", workDir.toString()),
            SedaVersion.V2_1,
            null,
            null
        );
        Work fromDisk = importService.importWork(
            new DiskImportContext(
                List.of("Thumbs.db"),
                false,
                "src/test/resources/PacketSamples/SampleWithoutLinksModelV2",
                workDir.toString()
            ),
            SedaVersion.V2_1,
            null,
            null
        );
        File usingTmpDir = workDir.resolve("sip-session.zip").toFile();
        File inTmpDir = workDir.resolve("TestSip.zip-tmpdir").resolve("disk-session.zip").toFile();
        File notUsingTmpDir = workDir.resolve("disk-session.zip").toFile();
        SessionService.save(fromSip, usingTmpDir.toString());
        SessionService.save(fromDisk, inTmpDir.toString());
        SessionService.save(fromDisk, notUsingTmpDir.toString());

        assertThat(SessionService.readContent(usingTmpDir.toString()).binaryOnDiskPaths()).isNotEmpty();
        assertThat(WorkDirService.findSessionsUsingTmpDirs(workDir.toString())).containsExactlyInAnyOrder(
            usingTmpDir,
            inTmpDir
        );
    }

    private static Work importedIn(Path workDir, String sample, boolean dip) throws Exception {
        String input = "../sedalib/src/test/resources/PacketSamples/" + sample;
        return new ImportService(Preferences.getInstance(), ImportService.USE_AS_IS).importWork(
            dip ? new DIPImportContext(input, workDir.toString()) : new SIPImportContext(input, workDir.toString()),
            SedaVersion.V2_1,
            null,
            null
        );
    }

    @Test
    void describesTheSessions(@TempDir Path workDir) throws Exception {
        File session = workDir.resolve("sip-session.zip").toFile();
        SessionService.save(importedIn(workDir, "TestSip.zip", false), session.toString());
        File tmpDir = workDir.resolve("TestSip.zip-tmpdir").toFile();

        SessionInfo info = WorkDirService.describeSessions(workDir.toString()).get(0);

        assertThat(info.getFile()).isEqualTo(session);
        assertThat(info.getSedaVersion()).isEqualTo(SedaVersion.V2_1);
        assertThat(info.getError()).isNull();
        assertThat(info.getMissingBinaryCount()).isZero();
        assertThat(info.getUsedTmpDirs()).containsExactly(tmpDir);

        String onDiskPath = SessionService.readContent(session.toString()).binaryOnDiskPaths().get(0);
        Files.delete(Path.of(onDiskPath));

        assertThat(WorkDirService.describeSessions(workDir.toString()).get(0).getMissingBinaryCount()).isEqualTo(1);
    }

    @Test
    void deletesSessionsAndTheTemporaryDirectoriesOnlyTheyUse(@TempDir Path workDir) throws Exception {
        Work fromSip = importedIn(workDir, "TestSip.zip", false);
        Work fromDip = importedIn(workDir, "TestDIP.zip", true);
        File sipA = workDir.resolve("sip-a.zip").toFile();
        File sipB = workDir.resolve("sip-b.zip").toFile();
        File dip = workDir.resolve("dip.zip").toFile();
        SessionService.save(fromSip, sipA.toString());
        SessionService.save(fromSip, sipB.toString());
        SessionService.save(fromDip, dip.toString());
        File sipTmpDir = workDir.resolve("TestSip.zip-tmpdir").toFile();
        File dipTmpDir = workDir.resolve("TestDIP.zip-tmpdir").toFile();
        String sipFile = SessionService.readContent(sipA.toString()).binaryOnDiskPaths().get(0);

        // another session uses it
        assertThat(
            WorkDirService.deleteSessions(workDir.toString(), List.of(sipA), true, List.of(), null).deletedTmpDirs()
        ).isEmpty();
        assertThat(sipA).doesNotExist();
        assertThat(sipTmpDir).isDirectory();

        // without the option, it is kept
        assertThat(
            WorkDirService.deleteSessions(workDir.toString(), List.of(dip), false, List.of(), null).deletedTmpDirs()
        ).isEmpty();
        assertThat(dip).doesNotExist();
        assertThat(dipTmpDir).isDirectory();

        // the opened work uses it
        assertThat(
            WorkDirService.deleteSessions(
                workDir.toString(),
                List.of(sipB),
                true,
                List.of(sipFile),
                null
            ).deletedTmpDirs()
        ).isEmpty();
        assertThat(sipB).doesNotExist();
        assertThat(sipTmpDir).isDirectory();

        SessionService.save(fromSip, sipA.toString());
        assertThat(
            WorkDirService.deleteSessions(workDir.toString(), List.of(sipA), true, List.of(), null).deletedTmpDirs()
        ).containsExactly(sipTmpDir);
        assertThat(sipTmpDir).doesNotExist();
        assertThat(dipTmpDir).isDirectory();
    }

    @Test
    void deletesAFileOrADirectoryRecursively(@TempDir Path dir) throws Exception {
        Files.createDirectories(dir.resolve("a/b"));
        Files.writeString(dir.resolve("a/b/c.txt"), "c");
        Files.writeString(dir.resolve("a/d.txt"), "d");

        assertThat(WorkDirService.deleteRecursively(new File(dir.toFile(), "a"), null)).isEqualTo(2);
        assertThat(dir.resolve("a")).doesNotExist();
    }

    @Test
    void shouldDeleteALinkToADirectoryWithoutItsTarget(@TempDir Path dir) throws Exception {
        Files.createDirectories(dir.resolve("outside"));
        Files.writeString(dir.resolve("outside/kept.txt"), "kept");
        Files.createDirectories(dir.resolve("a"));
        Files.createSymbolicLink(dir.resolve("a/link"), dir.resolve("outside"));

        WorkDirService.deleteRecursively(new File(dir.toFile(), "a"), null);

        assertThat(dir.resolve("a")).doesNotExist();
        assertThat(dir.resolve("outside/kept.txt")).exists();
    }

    @Test
    void shouldDeleteNoTemporaryDirectoryWhenAnotherSessionIsUnreadable(@TempDir Path workDir) throws Exception {
        // given
        File session = workDir.resolve("sip.zip").toFile();
        SessionService.save(importedIn(workDir, "TestSip.zip", false), session.toString());
        File tmpDir = workDir.resolve("TestSip.zip-tmpdir").toFile();
        // a copy of the session interrupted, which may use the same temporary directory
        Path unreadable = workDir.resolve("unreadable.zip");
        Files.copy(session.toPath(), unreadable);
        SessionServiceTest.truncate(unreadable);

        // when
        WorkDirService.SessionsDeletion deletion = WorkDirService.deleteSessions(
            workDir.toString(),
            List.of(session),
            true,
            List.of(),
            null
        );

        // then
        assertThat(session).doesNotExist();
        assertThat(tmpDir).isDirectory();
        assertThat(deletion.deletedTmpDirs()).isEmpty();
        assertThat(deletion.unreadableSessions()).containsExactly(unreadable.toFile());
    }

    @Test
    void shouldDeleteTheTemporaryDirectoriesWhenTheUnreadableSessionIsDeletedToo(@TempDir Path workDir)
        throws Exception {
        // given
        File session = workDir.resolve("sip.zip").toFile();
        SessionService.save(importedIn(workDir, "TestSip.zip", false), session.toString());
        File tmpDir = workDir.resolve("TestSip.zip-tmpdir").toFile();
        Path unreadable = workDir.resolve("unreadable.zip");
        Files.copy(session.toPath(), unreadable);
        SessionServiceTest.truncate(unreadable);

        // when
        WorkDirService.SessionsDeletion deletion = WorkDirService.deleteSessions(
            workDir.toString(),
            List.of(session, unreadable.toFile()),
            true,
            List.of(),
            null
        );

        // then
        assertThat(unreadable).doesNotExist();
        assertThat(tmpDir).doesNotExist();
        assertThat(deletion.deletedTmpDirs()).containsExactly(tmpDir);
        assertThat(deletion.unreadableSessions()).isEmpty();
    }

    @Test
    void shouldNotReportUnreadableSessionsWhenTheTemporaryDirectoriesAreKept(@TempDir Path workDir) throws Exception {
        // given
        File session = workDir.resolve("sip.zip").toFile();
        SessionService.save(importedIn(workDir, "TestSip.zip", false), session.toString());
        Path unreadable = workDir.resolve("unreadable.zip");
        Files.copy(session.toPath(), unreadable);
        SessionServiceTest.truncate(unreadable);

        // when
        WorkDirService.SessionsDeletion deletion = WorkDirService.deleteSessions(
            workDir.toString(),
            List.of(session),
            false,
            List.of(),
            null
        );

        // then
        assertThat(session).doesNotExist();
        assertThat(deletion.unreadableSessions()).isEmpty();
    }

    @Test
    void shouldCountOnlyTheMissingBinariesButKeepTheTemporaryDirectoriesOfAllThePaths(@TempDir Path workDir)
        throws Exception {
        // given
        Path binary = Files.createDirectories(workDir.resolve("Bdo.zip-tmpdir")).resolve("binary.txt");
        Files.writeString(binary, "b");
        Path auTmpDir = Files.createDirectories(workDir.resolve("Au.zip-tmpdir"));
        String missingAuDir = auTmpDir.resolve("deleted-au-dir").toString();
        String missingGroupDir = workDir.resolve("deleted-group-dir").toString();
        Path session = workDir.resolve("session.zip");
        SessionServiceTest.writeSession(
            session,
            "{\"dataObjectPackage\":{\"dataObjectGroupList\":[{\"binaryDataObjectList\":[{\"onDiskPath\":" +
            json(binary.toString()) +
            "}],\"onDiskPath\":" +
            json(missingGroupDir) +
            "}],\"ArchiveUnitList\":[{\"onDiskPath\":" +
            json(missingAuDir) +
            "}],\"ghostRootAu\":{\"onDiskPath\":null}},\"version\":\"V2_2\"}"
        );
        // another session using the temporary directory of the ArchiveUnit only
        Path other = workDir.resolve("other.zip");
        Files.writeString(auTmpDir.resolve("other-binary.txt"), "o");
        SessionServiceTest.writeSession(
            other,
            "{\"dataObjectPackage\":{\"dataObjectGroupList\":[{\"binaryDataObjectList\":[{\"onDiskPath\":" +
            json(auTmpDir.resolve("other-binary.txt").toString()) +
            "}]}]},\"version\":\"V2_2\"}"
        );

        // when
        SessionInfo info = WorkDirService.describeSessions(workDir.toString())
            .stream()
            .filter(i -> i.getFile().equals(session.toFile()))
            .findFirst()
            .orElseThrow();
        WorkDirService.SessionsDeletion deletion = WorkDirService.deleteSessions(
            workDir.toString(),
            List.of(other.toFile()),
            true,
            List.of(),
            null
        );

        // then
        assertThat(info.getError()).isNull();
        assertThat(info.getMissingBinaryCount()).isZero();
        assertThat(info.getUsedTmpDirs()).containsExactly(auTmpDir.toFile(), binary.getParent().toFile());
        assertThat(deletion.deletedTmpDirs()).isEmpty();
        assertThat(auTmpDir).isDirectory();
    }

    // a session holding the given paths of binaries only
    private static void writeSessionUsing(Path session, String... binaryPaths) throws Exception {
        StringBuilder bdos = new StringBuilder();
        for (String path : binaryPaths) {
            if (!bdos.isEmpty()) bdos.append(',');
            bdos.append("{\"onDiskPath\":").append(json(path)).append('}');
        }
        SessionServiceTest.writeSession(
            session,
            "{\"dataObjectPackage\":{\"dataObjectGroupList\":[{\"binaryDataObjectList\":[" +
            bdos +
            "]}]},\"version\":\"V2_2\"}"
        );
    }

    @Test
    void shouldKeepTheTemporaryDirectoryASessionIsSavedIn(@TempDir Path workDir) throws Exception {
        // given
        Path tmpDir = Files.createDirectories(workDir.resolve("Sip.zip-tmpdir"));
        Path binary = Files.writeString(tmpDir.resolve("binary.txt"), "b");
        // a session saved in the temporary directory, using no path
        Path inside = tmpDir.resolve("inside.zip");
        writeSessionUsing(inside);
        Path other = workDir.resolve("other.zip");
        writeSessionUsing(other, binary.toString());

        // when
        WorkDirService.SessionsDeletion deletion = WorkDirService.deleteSessions(
            workDir.toString(),
            List.of(other.toFile()),
            true,
            List.of(),
            null
        );

        // then
        assertThat(other).doesNotExist();
        assertThat(deletion.deletedTmpDirs()).isEmpty();
        assertThat(inside).exists();
        assertThat(binary).exists();
    }

    @Test
    void shouldKeepTheTemporaryDirectoryWhichIsItselfAPathInUse(@TempDir Path workDir) throws Exception {
        // given
        Path tmpDir = Files.createDirectories(workDir.resolve("Sip.zip-tmpdir"));
        Path binary = Files.writeString(tmpDir.resolve("binary.txt"), "b");
        Path session = workDir.resolve("session.zip");
        writeSessionUsing(session, binary.toString());

        // when the opened work is a reimport of the temporary directory, whose root is in use
        WorkDirService.SessionsDeletion deletion = WorkDirService.deleteSessions(
            workDir.toString(),
            List.of(session.toFile()),
            true,
            List.of(tmpDir.toString()),
            null
        );

        // then
        assertThat(session).doesNotExist();
        assertThat(deletion.deletedTmpDirs()).isEmpty();
        assertThat(binary).exists();
    }

    @Test
    void shouldDescribeAnUnreadableSessionWithAnErrorWithoutFailingTheOthers(@TempDir Path workDir) throws Exception {
        // given
        Path tmpDir = Files.createDirectories(workDir.resolve("Sip.zip-tmpdir"));
        Path binary = Files.writeString(tmpDir.resolve("binary.txt"), "b");
        Path readable = workDir.resolve("readable.zip");
        writeSessionUsing(readable, binary.toString());
        // an interrupted copy, saved in the temporary directory
        Path unreadable = tmpDir.resolve("unreadable.zip");
        Files.copy(readable, unreadable);
        SessionServiceTest.truncate(unreadable);

        // when
        List<SessionInfo> infos = WorkDirService.describeSessions(workDir.toString());

        // then
        assertThat(infos)
            .extracting(SessionInfo::getFile)
            .containsExactlyInAnyOrder(readable.toFile(), unreadable.toFile());
        SessionInfo unreadableInfo = infos
            .stream()
            .filter(i -> i.getFile().equals(unreadable.toFile()))
            .findFirst()
            .orElseThrow();
        assertThat(unreadableInfo.getSedaVersion()).isNull();
        assertThat(unreadableInfo.getError()).contains("ne permet pas de retrouver une session Resip");
        assertThat(unreadableInfo.getMissingBinaryCount()).isZero();
        // only the temporary directory it is saved in is known
        assertThat(unreadableInfo.getUsedTmpDirs()).containsExactly(tmpDir.toFile());
        SessionInfo readableInfo = infos
            .stream()
            .filter(i -> i.getFile().equals(readable.toFile()))
            .findFirst()
            .orElseThrow();
        assertThat(readableInfo.getSedaVersion()).isEqualTo(SedaVersion.V2_2);
        assertThat(readableInfo.getError()).isNull();
        assertThat(readableInfo.getUsedTmpDirs()).containsExactly(tmpDir.toFile());
    }

    @Test
    void shouldIgnoreThePathsOutOfTheWorkDirectory(@TempDir Path root) throws Exception {
        // given
        Path workDir = Files.createDirectories(root.resolve("work"));
        // a temporary directory named as one of the work directory, but out of it
        Path outside = Files.writeString(
            Files.createDirectories(root.resolve("Sip.zip-tmpdir")).resolve("binary.txt"),
            "o"
        );
        // a sibling directory whose path starts with the one of the work directory
        Path sibling = Files.writeString(
            Files.createDirectories(root.resolve("work-tmpdir")).resolve("binary.txt"),
            "s"
        );
        // goes out of the work directory through one of its temporary directories
        String escaping =
            workDir +
            File.separator +
            "Sip.zip-tmpdir" +
            File.separator +
            ".." +
            File.separator +
            ".." +
            File.separator +
            "Sip.zip-tmpdir" +
            File.separator +
            "binary.txt";
        Path session = workDir.resolve("session.zip");
        writeSessionUsing(session, escaping, outside.toString(), sibling.toString());

        // when
        SessionInfo info = WorkDirService.describeSessions(workDir.toString()).get(0);
        List<File> breaking = WorkDirService.findSessionsUsingTmpDirs(workDir.toString());
        WorkDirService.SessionsDeletion deletion = WorkDirService.deleteSessions(
            workDir.toString(),
            List.of(session.toFile()),
            true,
            List.of(),
            null
        );

        // then
        assertThat(info.getMissingBinaryCount()).isZero();
        assertThat(info.getUsedTmpDirs()).isEmpty();
        assertThat(breaking).isEmpty();
        assertThat(session).doesNotExist();
        assertThat(deletion.deletedTmpDirs()).isEmpty();
        assertThat(outside).exists();
        assertThat(sibling).exists();
    }

    @Test
    void shouldNotKeepATemporaryDirectoryForAPathInUseOutOfTheWorkDirectory(@TempDir Path root) throws Exception {
        // given
        Path workDir = Files.createDirectories(root.resolve("work"));
        Path tmpDir = Files.createDirectories(workDir.resolve("Sip.zip-tmpdir"));
        Path session = workDir.resolve("session.zip");
        writeSessionUsing(session, Files.writeString(tmpDir.resolve("binary.txt"), "b").toString());
        // paths in use out of the work directory, in a temporary directory of the same name
        Path outside = root.resolve("Sip.zip-tmpdir").resolve("binary.txt");
        String escaping =
            workDir +
            File.separator +
            "Sip.zip-tmpdir" +
            File.separator +
            ".." +
            File.separator +
            ".." +
            File.separator +
            "Sip.zip-tmpdir" +
            File.separator +
            "binary.txt";

        // when
        WorkDirService.SessionsDeletion deletion = WorkDirService.deleteSessions(
            workDir.toString(),
            List.of(session.toFile()),
            true,
            List.of(outside.toString(), escaping),
            null
        );

        // then
        assertThat(deletion.deletedTmpDirs()).containsExactly(tmpDir.toFile());
        assertThat(tmpDir).doesNotExist();
    }

    private static String json(String value) throws Exception {
        return new ObjectMapper().writeValueAsString(value);
    }
}
