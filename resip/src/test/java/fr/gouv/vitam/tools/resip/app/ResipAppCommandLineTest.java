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
package fr.gouv.vitam.tools.resip.app;

import fr.gouv.vitam.tools.resip.data.Work;
import fr.gouv.vitam.tools.resip.parameters.CreationContext;
import fr.gouv.vitam.tools.resip.parameters.DiskImportContext;
import fr.gouv.vitam.tools.resip.parameters.ExportContext;
import fr.gouv.vitam.tools.resip.parameters.Preferences;
import fr.gouv.vitam.tools.resip.service.ExportService;
import fr.gouv.vitam.tools.resip.service.ExportService.ExportType;
import fr.gouv.vitam.tools.resip.service.ImportResult;
import fr.gouv.vitam.tools.resip.service.ImportService;
import fr.gouv.vitam.tools.sedaschema.SedaVersion;
import org.apache.commons.io.FileUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The command line treatment of ReSIP: an import, then the generation of a SIP or a manifest.
 * <p>
 * {@link ResipApp#main(String[])} holds the whole treatment and calls {@code System.exit} on any
 * error, so it can't be called by a test: {@link #runCommandLineTreatment} does what it does once
 * its options are read, with the same services and the same settings.
 */
class ResipAppCommandLineTest {

    private static final String WORK_DIR = "target/tmpJunit/ResipAppCommandLine";
    private static final String SAMPLES = "src/test/resources/PacketSamples/";
    private static final String SAMPLE = SAMPLES + "SampleWithoutLinksModelV2";
    // the number of ArchiveUnits of the sample, imported from disk
    private static final int SAMPLE_ARCHIVE_UNIT_COUNT = 22;

    @BeforeEach
    void cleanWorkDir() throws IOException {
        FileUtils.deleteDirectory(new File(WORK_DIR));
        Files.createDirectories(Paths.get(WORK_DIR));
    }

    // ResipApp.main once its options are read: import, then export with the options of the
    // command line, without reindexation nor metadata filter
    private static Work runCommandLineTreatment(
        CreationContext creationContext,
        ExportContext exportContext,
        SedaVersion sedaVersion,
        String output,
        boolean generateSip
    ) throws Exception {
        ImportResult imported = new ImportService(Preferences.getInstance(), ImportService.USE_AS_IS).doImport(
            creationContext,
            sedaVersion,
            null,
            null
        );
        Work work = imported.toWork(creationContext, exportContext);
        ExportContext workExportContext = work.getExportContext();
        workExportContext.setOnDiskOutput(output);
        workExportContext.setHierarchicalArchiveUnits(false);
        workExportContext.setIndented(true);
        workExportContext.setReindex(false);
        workExportContext.setMetadataFilterFlag(false);
        new ExportService(Preferences.getInstance()).export(
            work,
            generateSip ? ExportType.SIP_ALL : ExportType.SIP_MANIFEST,
            null
        );
        return work;
    }

    private static DiskImportContext diskImport() {
        return new DiskImportContext(List.of("Thumbs.db"), false, SAMPLE, WORK_DIR);
    }

    // the ArchiveUnits are counted by their id, the references to a child having a RefID
    private static int count(String regex, String text) {
        Matcher matcher = Pattern.compile(regex).matcher(text);
        int count = 0;
        while (matcher.find()) count++;
        return count;
    }

    @ParameterizedTest
    @EnumSource(SedaVersion.class)
    void shouldGenerateASipOfTheDiskHierarchyInTheGivenVersion(SedaVersion sedaVersion) throws Exception {
        // given a directory imported from disk, as with --diskimport --sedaversion
        String sip = WORK_DIR + File.separator + "sip-" + sedaVersion + ".zip";

        // when the SIP is generated, as with --generatesip
        Work work = runCommandLineTreatment(diskImport(), new ExportContext(), sedaVersion, sip, true);

        // then the SIP holds a manifest in the version, with every ArchiveUnit and BinaryDataObject
        int bdoCount = work.getDataObjectPackage().getBdoInDataObjectPackageIdMap().size();
        assertThat(bdoCount).isPositive();
        String manifest;
        List<String> contentEntries = new ArrayList<>();
        try (ZipFile zipFile = new ZipFile(sip)) {
            ZipEntry manifestEntry = zipFile.getEntry("manifest.xml");
            assertThat(manifestEntry).isNotNull();
            manifest = new String(zipFile.getInputStream(manifestEntry).readAllBytes(), StandardCharsets.UTF_8);
            zipFile
                .stream()
                .filter(e -> !e.isDirectory() && !e.getName().equals("manifest.xml"))
                .forEach(e -> contentEntries.add(e.getName()));
        }
        assertThat(manifest).contains("xmlns=\"" + sedaVersion.getNamespace() + "\"");
        assertThat(count("<ArchiveUnit id=\"ID", manifest)).isEqualTo(SAMPLE_ARCHIVE_UNIT_COUNT);
        assertThat(count("<BinaryDataObject id=", manifest)).isEqualTo(bdoCount);
        assertThat(contentEntries).hasSize(bdoCount);
    }

    @Test
    void shouldGenerateTheWholeManifestWithoutReindexNorFilterWhateverTheContext() throws Exception {
        // given an export context asking a reindexation and keeping only the titles, as with --context
        ExportContext exportContext = new ExportContext(SAMPLES + "ExportContext.config");
        exportContext.setReindex(true);
        exportContext.setMetadataFilterFlag(true);
        exportContext.setKeptMetadataList(List.of("DescriptionLevel", "Title"));
        String manifestFile = WORK_DIR + File.separator + "manifest.xml";

        // when the manifest is generated, as with --manifest
        Work work = runCommandLineTreatment(diskImport(), exportContext, SedaVersion.V2_1, manifestFile, false);

        // then the manifest is in the default version, with the global metadata of the context and
        // all the metadata of the ArchiveUnits
        String manifest = Files.readString(Paths.get(manifestFile), StandardCharsets.UTF_8);
        assertThat(manifest).contains("xmlns=\"" + SedaVersion.V2_1.getNamespace() + "\"");
        assertThat(manifest).contains("SIP SEDA de test");
        assertThat(manifest).contains("<Writer>");
        assertThat(count("<ArchiveUnit id=\"ID", manifest)).isEqualTo(SAMPLE_ARCHIVE_UNIT_COUNT);
        assertThat(count("<BinaryDataObject id=", manifest)).isEqualTo(
            work.getDataObjectPackage().getBdoInDataObjectPackageIdMap().size()
        );
        assertThat(work.getExportContext().isReindex()).isFalse();
        assertThat(work.getDataObjectPackage().getExportMetadataList()).isNull();
    }
}
