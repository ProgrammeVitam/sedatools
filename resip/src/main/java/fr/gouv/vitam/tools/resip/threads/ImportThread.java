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
package fr.gouv.vitam.tools.resip.threads;

import fr.gouv.vitam.tools.mailextractlib.utils.MailExtractProgressLogger;
import fr.gouv.vitam.tools.resip.app.ResipGraphicApp;
import fr.gouv.vitam.tools.resip.data.Work;
import fr.gouv.vitam.tools.resip.event.EventBus;
import fr.gouv.vitam.tools.resip.event.SedaVersionChangedEvent;
import fr.gouv.vitam.tools.resip.frame.InOutDialog;
import fr.gouv.vitam.tools.resip.frame.UsedTmpDirDialog;
import fr.gouv.vitam.tools.resip.inout.MailImporter;
import fr.gouv.vitam.tools.resip.parameters.*;
import fr.gouv.vitam.tools.resip.utils.ResipException;
import fr.gouv.vitam.tools.resip.utils.ResipLogger;
import fr.gouv.vitam.tools.sedalib.core.ArchiveDeliveryRequestReply;
import fr.gouv.vitam.tools.sedalib.core.ArchiveTransfer;
import fr.gouv.vitam.tools.sedalib.inout.importer.*;
import fr.gouv.vitam.tools.sedalib.utils.SEDALibException;
import fr.gouv.vitam.tools.sedalib.utils.SEDALibProgressLogger;
import fr.gouv.vitam.tools.sedaschema.SedaVersion;

import javax.swing.*;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

import static fr.gouv.vitam.tools.resip.frame.UsedTmpDirDialog.*;
import static fr.gouv.vitam.tools.sedalib.utils.SEDALibProgressLogger.*;

/**
 * The type Import thread.
 */
public class ImportThread extends SwingWorker<String, String> {

    //input
    private Work work;
    private InOutDialog inOutDialog;
    //run output
    private String summary;
    private int fileCounter;
    private Throwable exitThrowable;
    // logger
    private SEDALibProgressLogger spl;

    /**
     * The SEDA version of the imported work, the one of the interface.
     */
    private final SedaVersion sedaVersion;

    /**
     * Instantiates a new Import thread.
     *
     * @param cc     the cc
     * @param dialog the dialog
     */
    public ImportThread(CreationContext cc, InOutDialog dialog) {
        this.work = new Work(null, cc, null);
        this.sedaVersion = ResipGraphicApp.getTheApp().treatmentParameters.getSedaVersion();
        this.inOutDialog = dialog;
        this.summary = null;
        this.exitThrowable = null;
        this.spl = null;
        dialog.setThread(this);
    }

    private void setWorkFromArchiveTransfer(ArchiveTransfer archiveTransfer) {
        work.setDataObjectPackage(archiveTransfer.getDataObjectPackage());
        ExportContext newExportContext = new ExportContext(Preferences.getInstance());
        if (archiveTransfer.getGlobalMetadata() != null) newExportContext.setArchiveTransferGlobalMetadata(
            archiveTransfer.getGlobalMetadata()
        );
        if (
            archiveTransfer.getDataObjectPackage().getManagementMetadataXmlData() != null
        ) newExportContext.setManagementMetadataXmlData(
            archiveTransfer.getDataObjectPackage().getManagementMetadataXmlData()
        );
        work.setExportContext(newExportContext);
    }

    private void setWorkFromArchiveDeliveryRequestReply(ArchiveDeliveryRequestReply archiveDeliveryRequestReply) {
        work.setDataObjectPackage(archiveDeliveryRequestReply.getDataObjectPackage());
        ExportContext newExportContext = new ExportContext(Preferences.getInstance());
        if (archiveDeliveryRequestReply.getGlobalMetadata() != null) newExportContext.setArchiveTransferGlobalMetadata(
            archiveDeliveryRequestReply.getGlobalMetadata()
        );
        if (
            archiveDeliveryRequestReply.getDataObjectPackage().getManagementMetadataXmlData() != null
        ) newExportContext.setManagementMetadataXmlData(
            archiveDeliveryRequestReply.getDataObjectPackage().getManagementMetadataXmlData()
        );
        work.setExportContext(newExportContext);
    }

    private void recursiveDelete(File inFile) throws InterruptedException {
        if (inFile.isDirectory()) {
            for (File f : inFile.listFiles()) recursiveDelete(f);
            inFile.delete(); //NOSONAR use the quickest method
        } else {
            inFile.delete(); //NOSONAR use the quickest method
            fileCounter++;
            doProgressLogIfStep(
                spl,
                SEDALibProgressLogger.OBJECTS_GROUP,
                fileCounter,
                fileCounter + " fichiers effacés"
            );
        }
    }

    private String getTmpDirTarget(String workDir, String srcPathName) throws ResipException, InterruptedException {
        String subDir = Paths.get(srcPathName).getFileName().toString() + "-tmpdir";
        String target = workDir + File.separator + subDir;
        if (Files.exists(Paths.get(target))) {
            UsedTmpDirDialog utdd = new UsedTmpDirDialog(ResipGraphicApp.getTheWindow(), workDir, subDir);
            utdd.setVisible(true);
            if (utdd.getReturnValue() == STATUS_CLEAN) {
                fileCounter = 0;
                recursiveDelete(new File(utdd.getResult()));
                doProgressLog(spl, SEDALibProgressLogger.STEP, fileCounter + " fichiers effacés au total", null);
                target = utdd.getResult();
            } else if ((utdd.getReturnValue() == STATUS_CONTINUE) || (utdd.getReturnValue() == STATUS_CHANGE)) {
                target = utdd.getResult();
            } else { // STATUS_CANCEL
                this.cancel(false);
                throw new ResipException("Opération annulée");
            }
        }
        return target;
    }

    private void doZipImport() throws ResipException, InterruptedException, SEDALibException {
        inOutDialog.extProgressTextArea.setText(
            "Import depuis un fichier zip en " + work.getCreationContext().getOnDiskInput() + "\n"
        );
        ZipImportContext zic = (ZipImportContext) work.getCreationContext();
        String target = getTmpDirTarget(zic.getWorkDir(), zic.getOnDiskInput());

        //TODO add preferences for compressed filename import
        String encoding;
        if (work.getCreationContext().getOnDiskInput().endsWith("zip")) encoding = "CP850";
        else encoding = "UTF8";
        CompressedFileToArchiveTransferImporter zi = new CompressedFileToArchiveTransferImporter(
            sedaVersion,
            work.getCreationContext().getOnDiskInput(),
            target,
            encoding,
            null,
            spl
        );
        for (String ip : zic.getIgnorePatternList()) zi.addIgnorePattern(ip);
        zi.doImport();
        setWorkFromArchiveTransfer(zi.getArchiveTransfer());
        summary = zi.getSummary();
    }

    private void doDiskImport() throws SEDALibException, InterruptedException {
        inOutDialog.extProgressTextArea.setText(
            "Import depuis une hiérarchie disque en " + work.getCreationContext().getOnDiskInput() + "\n"
        );
        DiskImportContext diskImportContext = (DiskImportContext) work.getCreationContext();
        DiskToArchiveTransferImporter di = new DiskToArchiveTransferImporter(
            sedaVersion,
            work.getCreationContext().getOnDiskInput(),
            diskImportContext.isNoLinkFlag(),
            null,
            spl
        );
        for (String ip : diskImportContext.getIgnorePatternList()) di.addIgnorePattern(ip);
        di.doImport();
        diskImportContext.setModelVersion(di.getModelVersion());
        setWorkFromArchiveTransfer(di.getArchiveTransfer());
        summary = di.getSummary();
    }

    private void doSIPImport() throws SEDALibException, InterruptedException, ResipException {
        inOutDialog.extProgressTextArea.setText(
            "Import depuis un fichier SIP en " + work.getCreationContext().getOnDiskInput() + "\n"
        );
        SIPImportContext sic = (SIPImportContext) work.getCreationContext();
        String target = getTmpDirTarget(sic.getWorkDir(), sic.getOnDiskInput());
        SIPToArchiveTransferImporter si = new SIPToArchiveTransferImporter(sic.getOnDiskInput(), target, spl);
        // a manifest without namespace is read in the version of the interface, as before the version was read
        si.setFallbackSedaVersion(sedaVersion);
        si.doImport();
        setWorkFromArchiveTransfer(si.getArchiveTransfer());
        summary = si.getSummary();
    }

    private void doDIPImport() throws ResipException, InterruptedException, SEDALibException {
        inOutDialog.extProgressTextArea.setText(
            "Import depuis un fichier DIP en " + work.getCreationContext().getOnDiskInput() + "\n"
        );
        DIPImportContext dic = (DIPImportContext) work.getCreationContext();
        String target = getTmpDirTarget(dic.getWorkDir(), dic.getOnDiskInput());
        DIPToArchiveDeliveryRequestReplyImporter si = new DIPToArchiveDeliveryRequestReplyImporter(
            dic.getOnDiskInput(),
            target,
            spl
        );
        si.setFallbackSedaVersion(sedaVersion);
        si.doImport();
        setWorkFromArchiveDeliveryRequestReply(si.getArchiveDeliveryRequestReply());
        summary = si.getSummary();
    }

    private void doCSVTreeImport() throws SEDALibException, InterruptedException {
        inOutDialog.extProgressTextArea.setText(
            "Import depuis un csv d'arbre de classement en " + work.getCreationContext().getOnDiskInput() + "\n"
        );
        CSVTreeImportContext ctic = (CSVTreeImportContext) work.getCreationContext();
        CSVTreeToDataObjectPackageImporter cti = new CSVTreeToDataObjectPackageImporter(
            sedaVersion,
            ctic.getOnDiskInput(),
            ctic.getCsvCharsetName(),
            ctic.getDelimiter(),
            spl
        );
        cti.doImport();
        work.setDataObjectPackage(cti.getDataObjectPackage());
        work.setExportContext(new ExportContext(Preferences.getInstance()));
        summary = cti.getSummary();
    }

    private void doCSVMetadataImportContext() throws SEDALibException, InterruptedException {
        inOutDialog.extProgressTextArea.setText(
            "Import depuis un csv de métadonnées en " + work.getCreationContext().getOnDiskInput() + "\n"
        );
        CSVMetadataImportContext cmic = (CSVMetadataImportContext) work.getCreationContext();
        CSVMetadataToDataObjectPackageImporter cmi = new CSVMetadataToDataObjectPackageImporter(
            sedaVersion,
            cmic.getOnDiskInput(),
            cmic.getCsvCharsetName(),
            cmic.getDelimiter(),
            spl
        );
        cmi.doImport();
        work.setDataObjectPackage(cmi.getDataObjectPackage());
        work.setExportContext(new ExportContext(Preferences.getInstance()));
        summary = cmi.getSummary();
    }

    private void doMailImportContext() throws ResipException, InterruptedException, SEDALibException {
        int localLogLevel;
        int localLogStep;
        inOutDialog.extProgressTextArea.setText(
            "Import depuis un conteneur courriel en " + work.getCreationContext().getOnDiskInput() + "\n"
        );
        if (ResipGraphicApp.getTheApp().interfaceParameters.isDebugFlag()) {
            localLogLevel = MailExtractProgressLogger.MESSAGE_DETAILS;
            localLogStep = 1;
        } else {
            localLogLevel = MailExtractProgressLogger.MESSAGE_GROUP;
            localLogStep = 1000;
        }
        MailExtractProgressLogger mepl = new MailExtractProgressLogger(
            ResipLogger.getGlobalLogger().getLogger(),
            localLogLevel,
            (count, log) -> {
                String newLog = inOutDialog.extProgressTextArea.getText() + "\n" + log;
                inOutDialog.extProgressTextArea.setText(newLog);
                inOutDialog.extProgressTextArea.setCaretPosition(newLog.length());
            },
            localLogStep,
            2,
            MailExtractProgressLogger.MESSAGE_GROUP,
            1000
        );
        mepl.setDebugFlag(ResipGraphicApp.getTheApp().interfaceParameters.isDebugFlag());
        MailImportContext mic = (MailImportContext) work.getCreationContext();
        String target = getTmpDirTarget(mic.getWorkDir(), mic.getOnDiskInput());
        MailImporter mi = new MailImporter(
            mic.isExtractMessageTextFile(),
            mic.isExtractMessageTextMetadata(),
            mic.isExtractAttachmentTextFile(),
            mic.isExtractAttachmentTextMetadata(),
            mic.getProtocol(),
            mic.getDefaultCharsetName(),
            mic.getOnDiskInput(),
            mic.getMailFolder(),
            target,
            mepl
        );
        mi.doExtract();
        doProgressLog(spl, GLOBAL, "resip: extraction terminée\n" + mi.getSummary(), null);

        List<Path> lp = new ArrayList<>();
        lp.add(Paths.get(mi.getTarget()));
        DiskToArchiveTransferImporter di = new DiskToArchiveTransferImporter(sedaVersion, lp, spl);
        for (String ip : new DiskImportContext(Preferences.getInstance()).getIgnorePatternList()) di.addIgnorePattern(
            ip
        );
        di.doImport();
        setWorkFromArchiveTransfer(di.getArchiveTransfer());
        summary = mi.getSummary() + "\n" + di.getSummary();
    }

    @Override
    public String doInBackground() {
        ResipGraphicApp.getTheApp().importThreadRunning = true;
        try {
            int localLogLevel;
            int localLogStep;
            if (ResipGraphicApp.getTheApp().interfaceParameters.isDebugFlag()) {
                localLogLevel = SEDALibProgressLogger.OBJECTS_WARNINGS;
                localLogStep = 1;
            } else {
                localLogLevel = SEDALibProgressLogger.OBJECTS_GROUP;
                localLogStep = 1000;
            }
            spl = new SEDALibProgressLogger(
                ResipLogger.getGlobalLogger().getLogger(),
                localLogLevel,
                (count, log) -> {
                    String newLog = inOutDialog.extProgressTextArea.getText() + "\n" + log;
                    inOutDialog.extProgressTextArea.setText(newLog);
                    inOutDialog.extProgressTextArea.setCaretPosition(newLog.length());
                },
                localLogStep,
                2,
                SEDALibProgressLogger.OBJECTS_GROUP,
                1000
            );
            spl.setDebugFlag(ResipGraphicApp.getTheApp().interfaceParameters.isDebugFlag());
            if (work.getCreationContext() instanceof ZipImportContext) doZipImport();
            else if (work.getCreationContext() instanceof DiskImportContext) doDiskImport();
            else if (work.getCreationContext() instanceof SIPImportContext) doSIPImport();
            else if (work.getCreationContext() instanceof DIPImportContext) doDIPImport();
            else if (work.getCreationContext() instanceof CSVTreeImportContext) doCSVTreeImport();
            else if (work.getCreationContext() instanceof CSVMetadataImportContext) doCSVMetadataImportContext();
            else if (work.getCreationContext() instanceof MailImportContext) doMailImportContext();
            if (work.getDataObjectPackage() != null) summary += "\n" + work.doVitamNormalize(spl);
        } catch (Throwable e) {
            exitThrowable = e;
            work = null;
            return "KO";
        }
        return "OK";
    }

    @Override
    protected void done() {
        ResipGraphicApp theApp = ResipGraphicApp.getTheApp();

        inOutDialog.okButton.setEnabled(true);
        inOutDialog.cancelButton.setEnabled(false);
        if (isCancelled()) doProgressLogWithoutInterruption(
            spl,
            GLOBAL,
            "resip: import annulé, les données n'ont pas été modifiées",
            null
        );
        else if (exitThrowable != null) {
            doProgressLogWithoutInterruption(
                spl,
                GLOBAL,
                "resip: erreur durant l'import, les données n'ont pas été modifiées",
                exitThrowable
            );
        } else {
            // a SIP or a DIP is read in the version of its manifest, the interface switches to it
            SedaVersion workSedaVersion = work.getDataObjectPackage().getSedaVersion();
            if (workSedaVersion != sedaVersion) {
                EventBus.publish(new SedaVersionChangedEvent(workSedaVersion));
                theApp.treatmentParameters.toPrefs(Preferences.getInstance());
                doProgressLogWithoutInterruption(
                    spl,
                    GLOBAL,
                    "resip: le manifest est en " +
                    workSedaVersion.displayString() +
                    ", l'interface passe dans cette version",
                    null
                );
            }
            work.getCreationContext().setSummary(summary);
            theApp.currentWork = work;
            theApp.setFilenameWork(null);
            theApp.setModifiedContext(true);
            theApp.setContextLoaded(true);
            ResipGraphicApp.getTheWindow().load();
            doProgressLogWithoutInterruption(spl, GLOBAL, "resip: import terminé", null);
            doProgressLogWithoutInterruption(spl, GLOBAL, summary, null);
            try {
                Preferences.getInstance().setPrefsImportDirFromChild(work.getCreationContext().getOnDiskInput());
            } catch (ResipException e) {
                doProgressLogWithoutInterruption(
                    spl,
                    GLOBAL,
                    "resip: la localisation d'import par défaut n'a pu être actualisée dans les préférences",
                    e
                );
            }
        }
        theApp.importThreadRunning = false;
    }
}
