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
package fr.gouv.vitam.tools.sedalib.core.seda;

import fr.gouv.vitam.tools.sedalib.utils.SEDALibException;
import fr.gouv.vitam.tools.sedalib.utils.SEDALibProgressLogger;
import fr.gouv.vitam.tools.sedaschema.SedaVersion;

import javax.xml.namespace.QName;
import javax.xml.stream.events.Attribute;
import javax.xml.stream.events.StartElement;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static fr.gouv.vitam.tools.sedalib.utils.SEDALibProgressLogger.doProgressLogWithoutInterruption;

/**
 * Finds the SEDA version a manifest is read in, from its root element.
 * <p>
 * In order:
 * <ol>
 *     <li>the version of its namespace, when sedalib knows it;</li>
 *     <li>the 2.1 for the SEDA 2.0 namespace, as sedalib has always read the 2.0 manifests with
 *     the 2.1 metadata;</li>
 *     <li>without namespace, the version of the XSD its {@code xsi:schemaLocation} or
 *     {@code xsi:noNamespaceSchemaLocation} attribute names, as {@code seda-2.2-main.xsd} or
 *     {@code seda-vitam-2.1-main.xsd};</li>
 *     <li>without namespace, the fallback version the caller gives, as the one of its interface.</li>
 * </ol>
 * A manifest in another namespace is refused: it is not SEDA, or in a version sedalib can't read.
 */
public final class ManifestSedaVersion {

    /**
     * The namespace of the SEDA 2.0.
     */
    public static final String SEDA_2_0_NAMESPACE = "fr:gouv:culture:archivesdefrance:seda:v2.0";

    private static final String XSI_NAMESPACE = "http://www.w3.org/2001/XMLSchema-instance";

    private static final Pattern XSD_VERSION = Pattern.compile("seda(?:-vitam)?-2\\.(\\d+)");

    // Private constructor to hide the implicit public one
    private ManifestSedaVersion() {}

    /**
     * Finds the SEDA version of a manifest.
     *
     * @param root                  the root element of the manifest
     * @param fallbackSedaVersion   the version of a manifest without namespace nor XSD hint, or null
     *                              to refuse it
     * @param sedaLibProgressLogger the progress logger, told when the version is not the one of the
     *                              namespace, or null
     * @return the SEDA version
     * @throws SEDALibException if the namespace is not a SEDA one, or if there is none and the
     *                          version can't be found
     */
    public static SedaVersion of(
        StartElement root,
        SedaVersion fallbackSedaVersion,
        SEDALibProgressLogger sedaLibProgressLogger
    ) throws SEDALibException {
        String namespace = root.getName().getNamespaceURI();
        SedaVersion sedaVersion = SedaVersion.fromNamespace(namespace);
        if (sedaVersion != null) return sedaVersion;

        if (SEDA_2_0_NAMESPACE.equals(namespace)) return told(
            SedaVersion.V2_1,
            "manifest en SEDA 2.0, lu en SEDA 2.1",
            sedaLibProgressLogger
        );
        if ((namespace != null) && !namespace.isEmpty()) throw new SEDALibException(
            "Le manifest n'est pas dans une version SEDA connue, son espace de noms est [" + namespace + "]"
        );

        sedaVersion = versionOfSchemaLocation(root);
        if (sedaVersion != null) return told(
            sedaVersion,
            "manifest sans espace de noms, lu en SEDA " + sedaVersion + " d'après sa XSD déclarée",
            sedaLibProgressLogger
        );
        if (fallbackSedaVersion != null) return told(
            fallbackSedaVersion,
            "manifest sans espace de noms ni XSD déclarée, lu en SEDA " + fallbackSedaVersion,
            sedaLibProgressLogger
        );
        throw new SEDALibException("Le manifest n'a pas d'espace de noms, sa version SEDA est inconnue");
    }

    private static SedaVersion versionOfSchemaLocation(StartElement root) {
        for (String attribute : new String[] { "schemaLocation", "noNamespaceSchemaLocation" }) {
            Attribute location = root.getAttributeByName(new QName(XSI_NAMESPACE, attribute));
            if (location == null) continue;
            Matcher matcher = XSD_VERSION.matcher(location.getValue());
            while (matcher.find()) {
                int minor = Integer.parseInt(matcher.group(1));
                // the 2.0 is read with the 2.1 metadata, as for its namespace
                if (minor == 0) return SedaVersion.V2_1;
                try {
                    return SedaVersion.from(2, minor);
                } catch (IllegalArgumentException e) {
                    // a version sedalib doesn't read, the next XSD named may be a known one
                }
            }
        }
        return null;
    }

    private static SedaVersion told(SedaVersion sedaVersion, String log, SEDALibProgressLogger sedaLibProgressLogger) {
        doProgressLogWithoutInterruption(sedaLibProgressLogger, SEDALibProgressLogger.GLOBAL, "sedalib: " + log, null);
        return sedaVersion;
    }
}
