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
package fr.gouv.vitam.tools.sedalib.core.json;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.deser.std.StdDeserializer;
import fr.gouv.vitam.tools.sedalib.core.*;
import fr.gouv.vitam.tools.sedalib.metadata.namedtype.ComplexListType;
import fr.gouv.vitam.tools.sedalib.utils.SEDALibException;
import fr.gouv.vitam.tools.sedalib.utils.SEDALibJsonProcessingException;
import fr.gouv.vitam.tools.sedaschema.SedaVersion;

import java.io.IOException;
import java.util.List;

/**
 * The Class DataObjectPackageDeserializer.
 * <p>
 * Class for a Jackson deserializer for DataObjectPackage
 */
public class DataObjectPackageDeserializer extends StdDeserializer<DataObjectPackage> {

    /**
     * The Constant serialVersionUID.
     */
    private static final long serialVersionUID = -2569548330768460468L;

    /**
     * The JSON field holding the SEDA version of the package.
     */
    public static final String SEDA_VERSION_FIELD = "sedaVersion";

    /**
     * The deserialization attribute giving the SEDA version of a package saved without it, before
     * the version was part of the package.
     */
    public static final String SEDA_VERSION_ATTRIBUTE = "sedalib.sedaVersion";

    /**
     * The JSON field holding the digest algorithm of the package. A package saved without it, before
     * the algorithm was configurable, is in SHA-512.
     */
    public static final String DIGEST_ALGORITHM_FIELD = "digestAlgorithm";

    /**
     * Instantiates a new DataObjectPackage deserializer.
     */
    public DataObjectPackageDeserializer() {
        this(null);
    }

    /**
     * Instantiates a new DataObjectPackage deserializer.
     *
     * @param t the t
     */
    public DataObjectPackageDeserializer(Class<DataObjectPackage> t) {
        super(t);
    }

    /* (non-Javadoc)
     * @see com.fasterxml.jackson.databind.JsonDeserializer#deserialize(com.fasterxml.jackson.core.JsonParser, com.fasterxml.jackson.databind.DeserializationContext)
     */
    @Override
    public DataObjectPackage deserialize(JsonParser parser, DeserializationContext deserializer) throws IOException {
        DataObjectPackage dataObjectPackage = null;

        parser.disable(JsonParser.Feature.AUTO_CLOSE_SOURCE);
        try {
            while (parser.nextToken() != JsonToken.END_OBJECT) {
                String fieldname = parser.getCurrentName();
                parser.nextToken();
                if (SEDA_VERSION_FIELD.equals(fieldname)) {
                    // the content is read in the version, which can't be learnt once it is read
                    if (dataObjectPackage != null) throw new SEDALibJsonProcessingException(
                        "Erreur dans la deserialisation du DataObjectPackage\n->La version SEDA doit précéder son contenu"
                    );
                    dataObjectPackage = new DataObjectPackage(sedaVersionOf(parser.getText()));
                    continue;
                }
                if (dataObjectPackage == null) dataObjectPackage = new DataObjectPackage(
                    savedWithoutVersion(deserializer)
                );
                switch (fieldname) {
                    case "dataObjectGroupList":
                        while (parser.nextToken() != JsonToken.END_ARRAY) {
                            DataObjectGroup og = parser.readValueAs(DataObjectGroup.class);
                            restoreSedaVersion(og, dataObjectPackage.getSedaVersion());
                            dataObjectPackage.addDataObjectGroup(og);
                            for (BinaryDataObject bdo : og.getBinaryDataObjectList()) dataObjectPackage.addDataObjectPackageIdElement(
                                bdo
                            );
                            for (PhysicalDataObject pdo : og.getPhysicalDataObjectList()) dataObjectPackage.addDataObjectPackageIdElement(
                                pdo
                            );
                        }
                        break;
                    case "ArchiveUnitList":
                        while (parser.nextToken() != JsonToken.END_ARRAY) {
                            ArchiveUnit au = parser.readValueAs(ArchiveUnit.class);
                            dataObjectPackage.addArchiveUnit(au);
                        }
                        break;
                    case "ghostRootAu":
                        ArchiveUnit au = parser.readValueAs(ArchiveUnit.class);
                        dataObjectPackage.setGhostRootAu(au);
                        break;
                    case "vitamNormalizationStatus":
                        int status = parser.readValueAs(Integer.class);
                        dataObjectPackage.setVitamNormalizationStatus(status);
                        break;
                    case DIGEST_ALGORITHM_FIELD:
                        dataObjectPackage.setDigestAlgorithm(parser.getText());
                        break;
                    default:
                    // ignore other fields
                }
            }
        } catch (SEDALibException e) {
            throw new SEDALibJsonProcessingException(
                "Erreur dans la deserialisation de l'ArchiveTransfer\n->" + e.getMessage()
            );
        }

        return dataObjectPackage != null ? dataObjectPackage : new DataObjectPackage(savedWithoutVersion(deserializer));
    }

    // the json metadata are built without their SEDA version, the one of the package
    private static void restoreSedaVersion(DataObjectGroup og, SedaVersion sedaVersion) {
        if (og.logBook != null) ComplexListType.restoreSedaVersion(List.of(og.logBook), sedaVersion);
        for (BinaryDataObject bdo : og.getBinaryDataObjectList()) ComplexListType.restoreSedaVersion(
            bdo.getMetadataList(),
            sedaVersion
        );
        for (PhysicalDataObject pdo : og.getPhysicalDataObjectList()) ComplexListType.restoreSedaVersion(
            pdo.getMetadataList(),
            sedaVersion
        );
    }

    private static SedaVersion sedaVersionOf(String label) throws SEDALibJsonProcessingException {
        try {
            return SedaVersion.from(label);
        } catch (IllegalArgumentException e) {
            throw new SEDALibJsonProcessingException(
                "Erreur dans la deserialisation du DataObjectPackage\n->Version SEDA [" + label + "] inconnue"
            );
        }
    }

    private static SedaVersion savedWithoutVersion(DeserializationContext deserializer)
        throws SEDALibJsonProcessingException {
        Object version = deserializer.getAttribute(SEDA_VERSION_ATTRIBUTE);
        if (version == null) throw new SEDALibJsonProcessingException(
            "Erreur dans la deserialisation du DataObjectPackage\n->Version SEDA absente, ou placée après le contenu qu'elle doit précéder"
        );
        return (SedaVersion) version;
    }
}
