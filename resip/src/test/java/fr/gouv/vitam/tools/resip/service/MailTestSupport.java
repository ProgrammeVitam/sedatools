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

import fr.gouv.vitam.tools.mailextractlib.core.StoreExtractor;
import fr.gouv.vitam.tools.mailextractlib.utils.MailExtractProgressLogger;
import fr.gouv.vitam.tools.resip.app.ResipGraphicApp;
import fr.gouv.vitam.tools.resip.parameters.InterfaceParameters;
import fr.gouv.vitam.tools.sedalib.core.ArchiveUnit;
import fr.gouv.vitam.tools.sedalib.utils.SEDALibException;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.stream.Collectors;

/**
 * What the mail extraction tests need: the extractors, a progress logger, and a stand-in for the
 * graphic application.
 */
final class MailTestSupport {

    /**
     * The mbox of mailextractlib, of four messages.
     */
    static final Path SENT_MBOX = Paths.get("../mailextractlib/src/test/resources/mbox/Sent.mbox");

    /**
     * The titles of the four messages of {@link #SENT_MBOX}.
     */
    static final List<String> SENT_MBOX_MESSAGES = List.of(
        "Test message 1",
        "Test message 2",
        "Test message 3",
        "Test message 4"
    );

    private MailTestSupport() {}

    /**
     * Subscribes the mail extractors, as the graphic application does at its start, and gives a
     * progress logger.
     *
     * @return the progress logger of a mail extraction
     */
    static MailExtractProgressLogger initMailExtraction() {
        StoreExtractor.initDefaultExtractors(false);
        return new MailExtractProgressLogger(
            LoggerFactory.getLogger(MailTestSupport.class),
            MailExtractProgressLogger.MESSAGE_GROUP
        );
    }

    /**
     * Sets a graphic application, not started, with the default interface parameters.
     * <p>
     * MailImporter reads the debug flag of the graphic application, and fails without it.
     *
     * @throws ReflectiveOperationException if the stand-in can't be set
     */
    static void setGraphicAppStandIn() throws ReflectiveOperationException {
        Field unsafeField = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        sun.misc.Unsafe unsafe = (sun.misc.Unsafe) unsafeField.get(null);
        ResipGraphicApp app = (ResipGraphicApp) unsafe.allocateInstance(ResipGraphicApp.class);
        app.interfaceParameters = new InterfaceParameters();
        setTheApp(app);
    }

    /**
     * Removes the graphic application stand-in.
     *
     * @throws ReflectiveOperationException if the stand-in can't be removed
     */
    static void removeGraphicAppStandIn() throws ReflectiveOperationException {
        setTheApp(null);
    }

    private static void setTheApp(ResipGraphicApp app) throws ReflectiveOperationException {
        Field theApp = ResipGraphicApp.class.getDeclaredField("theApp");
        theApp.setAccessible(true);
        theApp.set(null, app);
    }

    /**
     * @param archiveUnits some ArchiveUnits
     * @return the titles of the ones of a message, in a mail extraction
     */
    static List<String> messageTitles(List<ArchiveUnit> archiveUnits) {
        return archiveUnits
            .stream()
            .map(MailTestSupport::title)
            .filter(t -> t.startsWith("Test message"))
            .collect(Collectors.toList());
    }

    static String title(ArchiveUnit archiveUnit) {
        try {
            return archiveUnit.getContent().getSimpleMetadata("Title");
        } catch (SEDALibException e) {
            throw new IllegalStateException(e);
        }
    }
}
