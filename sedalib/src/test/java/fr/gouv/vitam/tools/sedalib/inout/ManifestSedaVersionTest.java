package fr.gouv.vitam.tools.sedalib.inout;

import fr.gouv.vitam.tools.sedalib.core.ArchiveDeliveryRequestReply;
import fr.gouv.vitam.tools.sedalib.core.ArchiveTransfer;
import fr.gouv.vitam.tools.sedalib.core.GlobalMetadata;
import fr.gouv.vitam.tools.sedalib.inout.importer.DiskToArchiveTransferImporter;
import fr.gouv.vitam.tools.sedalib.utils.SEDALibException;
import fr.gouv.vitam.tools.sedalib.xml.SEDAXMLEventReader;
import fr.gouv.vitam.tools.sedalib.xml.SEDAXMLStreamWriter;
import fr.gouv.vitam.tools.sedaschema.SedaVersion;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipFile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * A manifest is read in the SEDA version of its namespace.
 */
class ManifestSedaVersionTest {

    private static final String SAMPLE = "src/test/resources/PacketSamples/SampleWithoutLinksModelV1";

    private static String manifestIn(SedaVersion sedaVersion) throws Exception {
        DiskToArchiveTransferImporter di = new DiskToArchiveTransferImporter(sedaVersion, SAMPLE, null);
        di.doImport();
        GlobalMetadata globalMetadata = new GlobalMetadata();
        globalMetadata.messageIdentifier = "MessageIdentifier0";
        globalMetadata.archivalAgreement = "ArchivalAgreement0";
        globalMetadata.codeListVersionsXmlData =
            "<CodeListVersions><ReplyCodeListVersion>ReplyCodeListVersion0</ReplyCodeListVersion></CodeListVersions>";
        globalMetadata.archivalAgencyIdentifier = "Identifier4";
        globalMetadata.transferringAgencyIdentifier = "Identifier5";
        di.getArchiveTransfer().setGlobalMetadata(globalMetadata);

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (SEDAXMLStreamWriter xmlWriter = new SEDAXMLStreamWriter(baos, 2)) {
            di.getArchiveTransfer().toSedaXml(xmlWriter, true, null);
        }
        return baos.toString(StandardCharsets.UTF_8);
    }

    private static ArchiveTransfer read(String manifest) throws Exception {
        return read(manifest, null);
    }

    private static ArchiveTransfer read(String manifest, SedaVersion fallbackSedaVersion) throws Exception {
        try (
            SEDAXMLEventReader xmlReader = new SEDAXMLEventReader(
                new ByteArrayInputStream(manifest.getBytes(StandardCharsets.UTF_8))
            )
        ) {
            return ArchiveTransfer.fromSedaXml(xmlReader, fallbackSedaVersion, SAMPLE, null);
        }
    }

    // removes the SEDA namespace, and replaces the declared XSD by one without namespace, or by none
    private static String withoutNamespace(String manifest, String noNamespaceXsd) {
        return manifest
            .replaceFirst(" xmlns=\"fr:gouv:culture:archivesdefrance:seda:v2\\.\\d\"", "")
            .replaceFirst(
                " xsi:schemaLocation=\"[^\"]*\"",
                noNamespaceXsd == null ? "" : " xsi:noNamespaceSchemaLocation=\"" + noNamespaceXsd + "\""
            );
    }

    @ParameterizedTest
    @EnumSource(value = SedaVersion.class, names = { "V2_1", "V2_2", "V2_3" })
    void readsTheManifestInTheVersionOfItsNamespace(SedaVersion sedaVersion) throws Exception {
        ArchiveTransfer archiveTransfer = read(manifestIn(sedaVersion));

        assertThat(archiveTransfer.getSedaVersion()).isEqualTo(sedaVersion);
        assertThat(archiveTransfer.getDataObjectPackage().getSedaVersion()).isEqualTo(sedaVersion);
    }

    @Test
    void refusesAManifestInAnUnknownVersion() throws Exception {
        String manifest = manifestIn(SedaVersion.V2_1).replace(
            "fr:gouv:culture:archivesdefrance:seda:v2.1",
            "fr:gouv:culture:archivesdefrance:seda:v9.9"
        );

        assertThatThrownBy(() -> read(manifest))
            .isInstanceOf(SEDALibException.class)
            .hasMessageContaining("fr:gouv:culture:archivesdefrance:seda:v9.9");
    }

    @Test
    void shouldReadASeda20ManifestWithTheSeda21Metadata() throws Exception {
        // Given
        String manifest = manifestIn(SedaVersion.V2_1).replace(
            "fr:gouv:culture:archivesdefrance:seda:v2.1",
            "fr:gouv:culture:archivesdefrance:seda:v2.0"
        );

        // When
        ArchiveTransfer archiveTransfer = read(manifest);

        // Then
        assertThat(archiveTransfer.getSedaVersion()).isEqualTo(SedaVersion.V2_1);
    }

    @Test
    void shouldReadAManifestWithoutNamespaceInTheVersionOfItsDeclaredXsd() throws Exception {
        // Given
        String manifest = withoutNamespace(manifestIn(SedaVersion.V2_2), "seda-vitam-2.2-main.xsd");

        // When the fallback version differs
        ArchiveTransfer archiveTransfer = read(manifest, SedaVersion.V2_1);

        // Then the declared XSD wins
        assertThat(archiveTransfer.getSedaVersion()).isEqualTo(SedaVersion.V2_2);
        assertThat(archiveTransfer.getDataObjectPackage().getSedaVersion()).isEqualTo(SedaVersion.V2_2);
    }

    @Test
    void shouldReadAManifestWithoutNamespaceNorXsdInTheFallbackVersion() throws Exception {
        // Given
        String manifest = withoutNamespace(manifestIn(SedaVersion.V2_3), null);

        // When
        ArchiveTransfer archiveTransfer = read(manifest, SedaVersion.V2_3);

        // Then
        assertThat(archiveTransfer.getSedaVersion()).isEqualTo(SedaVersion.V2_3);
    }

    @Test
    void shouldRefuseAManifestWithoutNamespaceNorXsdWhenNoFallbackIsGiven() throws Exception {
        // Given
        String manifest = withoutNamespace(manifestIn(SedaVersion.V2_1), null);

        // When / Then
        assertThatThrownBy(() -> read(manifest))
            .isInstanceOf(SEDALibException.class)
            .hasMessageContaining("pas d'espace de noms");
    }

    @Test
    void shouldReadADipWithoutNamespaceInTheVersionOfItsDeclaredXsd() throws Exception {
        // Given the manifest of a Vitam DIP, in SEDA 2.1
        String manifest;
        try (ZipFile zip = new ZipFile("src/test/resources/PacketSamples/TestDIP.zip")) {
            manifest = new String(
                zip.getInputStream(zip.getEntry("manifest.xml")).readAllBytes(),
                StandardCharsets.UTF_8
            );
        }
        String withoutNamespace = withoutNamespace(manifest, "seda-vitam-2.1-main.xsd");

        // When
        ArchiveDeliveryRequestReply dip;
        try (
            SEDAXMLEventReader xmlReader = new SEDAXMLEventReader(
                new ByteArrayInputStream(withoutNamespace.getBytes(StandardCharsets.UTF_8))
            )
        ) {
            dip = ArchiveDeliveryRequestReply.fromSedaXml(xmlReader, SedaVersion.V2_3, "target/tmpJunit/DIP", null);
        }

        // Then
        assertThat(dip.getSedaVersion()).isEqualTo(SedaVersion.V2_1);
    }
}
