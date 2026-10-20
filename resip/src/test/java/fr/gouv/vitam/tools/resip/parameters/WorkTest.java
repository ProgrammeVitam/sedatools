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
package fr.gouv.vitam.tools.resip.parameters;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.node.ObjectNode;
import fr.gouv.vitam.tools.resip.UseTestFiles;
import fr.gouv.vitam.tools.resip.data.Work;
import fr.gouv.vitam.tools.resip.service.SessionService;
import fr.gouv.vitam.tools.resip.utils.ResipException;
import fr.gouv.vitam.tools.resip.utils.ResipLogger;
import fr.gouv.vitam.tools.sedalib.core.ArchiveTransfer;
import fr.gouv.vitam.tools.sedalib.core.BinaryDataObject;
import fr.gouv.vitam.tools.sedalib.core.DataObjectPackage;
import fr.gouv.vitam.tools.sedalib.core.json.DataObjectPackageDeserializer;
import fr.gouv.vitam.tools.sedalib.core.json.DataObjectPackageSerializer;
import fr.gouv.vitam.tools.sedalib.inout.importer.DiskToArchiveTransferImporter;
import fr.gouv.vitam.tools.sedalib.utils.SEDALibException;
import fr.gouv.vitam.tools.sedalib.utils.SEDALibProgressLogger;
import fr.gouv.vitam.tools.sedaschema.SedaVersion;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The type Work test.
 */
class WorkTest implements UseTestFiles {

    private void setWorkFromArchiveTransfer(Work work, ArchiveTransfer archiveTransfer) {
        work.setDataObjectPackage(archiveTransfer.getDataObjectPackage());
        ExportContext newExportContext = new ExportContext();
        newExportContext.setDefaultPrefs();
        newExportContext.setArchiveTransferGlobalMetadata(archiveTransfer.getGlobalMetadata());
        newExportContext.setManagementMetadataXmlData(
            archiveTransfer.getDataObjectPackage().getManagementMetadataXmlData()
        );
        work.setExportContext(newExportContext);
    }

    /**
     * Test resip work serialization deserialization.
     *
     * @throws ResipException        the resip exception
     * @throws FileNotFoundException the file not found exception
     * @throws IOException           the io exception
     * @throws InterruptedException  the interrupted exception
     * @throws SEDALibException      the seda lib exception
     */
    @Test
    void TestResipWorkSerializationDeserialization()
        throws ResipException, FileNotFoundException, IOException, InterruptedException, SEDALibException {
        String destLog = "./target/tmpJunit/" + File.separator + "junit_log.log";

        SEDALibProgressLogger spl = new SEDALibProgressLogger(
            ResipLogger.getGlobalLogger().getLogger(),
            SEDALibProgressLogger.OBJECTS_GROUP
        );

        List<String> ignorePatternList = new ArrayList<>(2);
        ignorePatternList.add("Thumbs.db");
        ignorePatternList.add("pagefile.sys");
        ExportContext gmc = new ExportContext("src/test/resources/PacketSamples/ExportContext.config");
        CreationContext oic = new DiskImportContext(
            ignorePatternList,
            false,
            "src/test/resources/PacketSamples/SampleWithoutLinksModelV2",
            destLog
        );
        Work ow = new Work(null, oic, gmc);

        DiskToArchiveTransferImporter di = new DiskToArchiveTransferImporter(
            SedaVersion.V2_1,
            ow.getCreationContext().getOnDiskInput(),
            spl
        );
        for (String ip : ((DiskImportContext) ow.getCreationContext()).getIgnorePatternList()) di.addIgnorePattern(ip);
        di.doImport();
        ((DiskImportContext) ow.getCreationContext()).setModelVersion(di.getModelVersion());
        setWorkFromArchiveTransfer(ow, di.getArchiveTransfer());

        // assert macro results
        assertEquals(22, ow.getDataObjectPackage().getAuInDataObjectPackageIdMap().size());
        assertEquals(11, ow.getDataObjectPackage().getDogInDataObjectPackageIdMap().size());

        // create jackson object mapper
        ObjectMapper mapper = new ObjectMapper();
        SimpleModule module = new SimpleModule();
        module.addSerializer(DataObjectPackage.class, new DataObjectPackageSerializer());
        module.addDeserializer(DataObjectPackage.class, new DataObjectPackageDeserializer());
        mapper.registerModule(module);
        mapper.enable(SerializationFeature.INDENT_OUTPUT);

        String s = mapper.writeValueAsString(gmc);
        System.out.println(s);

        // assert archiveTransfer serialization/deserialization
        String ssip = mapper.writeValueAsString(ow);
        mapper.writeValue(new FileOutputStream("./target/tmpJunit/junit_resiptWork.json"), ow);
        Work dssip = mapper.readValue(ssip, Work.class);
        String sdssip = mapper.writeValueAsString(dssip);
        mapper.writeValue(new FileOutputStream("./target/tmpJunit/junit_resiptWork_after.json"), dssip);
        assertEquals(ssip, sdssip);
    }

    /**
     * Test that the SEDA version of a work is saved and read back, so that a save file
     * created by Resip can be loaded again without any interface version switch.
     *
     * @throws ResipException the resip exception
     * @throws IOException    the io exception
     */
    @Test
    void TestResipWorkSedaVersionSerializationDeserialization() throws ResipException, IOException {
        String file = "./target/tmpJunit/junit_resipWork_seda22.rsp";
        new File("./target/tmpJunit").mkdirs();

        Work ow = new Work(new DataObjectPackage(SedaVersion.V2_2), null, new ExportContext());
        SessionService.save(ow, file);

        assertEquals(SedaVersion.V2_2, SessionService.readSedaVersion(file));
        assertEquals(SedaVersion.V2_2, SessionService.load(file).getVersion());
    }

    /**
     * Test that a save file created before the SEDA version was serialized is still
     * readable, and is considered as a SEDA 2.1 one.
     *
     * @throws ResipException the resip exception
     * @throws IOException    the io exception
     */
    @Test
    void TestResipWorkWithoutSedaVersionIsReadAsSeda21() throws ResipException, IOException {
        String file = "./target/tmpJunit/junit_resipWork_seda22.rsp";
        String legacyFile = "./target/tmpJunit/junit_resipWork_legacy.rsp";
        new File("./target/tmpJunit").mkdirs();

        SessionService.save(new Work(new DataObjectPackage(SedaVersion.V2_2), null, new ExportContext()), file);
        removeVersionFromSaveFile(file, legacyFile);

        assertEquals(SedaVersion.V2_1, SessionService.readSedaVersion(legacyFile));
    }

    @Test
    void shouldReadAnOldSessionWithoutAnySedaVersionAsSeda21() throws Exception {
        // Given a session saved before the SEDA version was serialized, neither in the work nor in its package
        String file = "./target/tmpJunit/junit_resipWork_disk.rsp";
        String legacyFile = "./target/tmpJunit/junit_resipWork_disk_legacy.rsp";
        new File("./target/tmpJunit").mkdirs();
        DiskToArchiveTransferImporter di = new DiskToArchiveTransferImporter(
            SedaVersion.V2_1,
            "src/test/resources/PacketSamples/SampleWithoutLinksModelV2",
            null
        );
        di.doImport();
        SessionService.save(new Work(di.getArchiveTransfer().getDataObjectPackage(), null, new ExportContext()), file);
        removeVersionFromSaveFile(file, legacyFile, true);

        // When
        Work work = SessionService.load(legacyFile);

        // Then the package and the metadata of its binaries are in SEDA 2.1
        assertThat(work.getDataObjectPackage().getSedaVersion()).isEqualTo(SedaVersion.V2_1);
        assertThat(work.getDataObjectPackage().getBdoInDataObjectPackageIdMap()).isNotEmpty();
        for (BinaryDataObject bdo : work.getDataObjectPackage().getBdoInDataObjectPackageIdMap().values()) {
            assertThat(bdo.getMetadataFormatIdentification().getSedaVersion()).isEqualTo(SedaVersion.V2_1);
        }
    }

    private void removeVersionFromSaveFile(String source, String destination) throws IOException {
        removeVersionFromSaveFile(source, destination, false);
    }

    private void removeVersionFromSaveFile(String source, String destination, boolean alsoFromThePackage)
        throws IOException {
        ObjectMapper mapper = new ObjectMapper();
        JsonNode workNode;
        try (ZipInputStream zis = new ZipInputStream(new FileInputStream(source))) {
            zis.getNextEntry();
            workNode = mapper.readTree(zis);
        }
        ((ObjectNode) workNode).remove("version");
        if (alsoFromThePackage) ((ObjectNode) workNode.get("dataObjectPackage")).remove(
                DataObjectPackageDeserializer.SEDA_VERSION_FIELD
            );
        try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(destination))) {
            zos.putNextEntry(new ZipEntry("work.json"));
            zos.write(mapper.writeValueAsBytes(workNode));
            zos.closeEntry();
        }
    }
}
