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

import fr.gouv.vitam.tools.resip.data.Work;
import fr.gouv.vitam.tools.resip.parameters.Preferences;
import fr.gouv.vitam.tools.sedalib.core.ArchiveUnit;
import fr.gouv.vitam.tools.sedalib.core.DataObjectPackage;

import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The identifiers of a package before and after a reindexation, which numbers them from ID10 on,
 * the ArchiveUnits first in tree order.
 */
final class ContinuousIds {

    private static final int FIRST_ID = 10;

    private ContinuousIds() {}

    /**
     * Adds files under the first ArchiveUnit of the sample work, which get identifiers after all
     * the ones of the work: the identifiers are no more in tree order.
     *
     * @param work the sample work
     * @throws Exception if the files can't be added
     */
    static void breakTreeOrder(Work work) throws Exception {
        AddService addService = new AddService(Preferences.getInstance(), ImportService.USE_AS_IS);
        ArchiveUnit first = work
            .getDataObjectPackage()
            .getGhostRootAu()
            .getChildrenAuList()
            .getArchiveUnitList()
            .get(0);
        ImportResult imported = addService.importFiles(
            work,
            List.of(Paths.get("src/test/resources/PacketSamples/SampleWithoutLinksModelV2/Root/Node 2")),
            null
        );
        addService.addTo(work, first, imported.getDataObjectPackage());
        assertThat(archiveUnitIdsInTreeOrder(work.getDataObjectPackage())).isNotEqualTo(
            expectedIds(work.getDataObjectPackage().getArchiveUnitCount())
        );
    }

    /**
     * @param dataObjectPackage a package
     * @return the identifiers of its ArchiveUnits, in tree order
     */
    static List<String> archiveUnitIdsInTreeOrder(DataObjectPackage dataObjectPackage) {
        Set<String> ids = new LinkedHashSet<>();
        addIdsUnder(dataObjectPackage.getGhostRootAu(), ids);
        return new ArrayList<>(ids);
    }

    private static void addIdsUnder(ArchiveUnit archiveUnit, Set<String> ids) {
        for (ArchiveUnit child : archiveUnit.getChildrenAuList().getArchiveUnitList()) {
            if (ids.add(child.getInDataObjectPackageId())) addIdsUnder(child, ids);
        }
    }

    /**
     * Checks that the identifiers of the ArchiveUnits are continuous in tree order, followed by the
     * ones of the DataObjects.
     *
     * @param dataObjectPackage a package
     */
    static void assertContinuous(DataObjectPackage dataObjectPackage) {
        int archiveUnitCount = dataObjectPackage.getAuInDataObjectPackageIdMap().size();
        assertThat(archiveUnitIdsInTreeOrder(dataObjectPackage)).isEqualTo(expectedIds(archiveUnitCount));
        Set<String> allIds = new LinkedHashSet<>(dataObjectPackage.getAuInDataObjectPackageIdMap().keySet());
        allIds.addAll(dataObjectPackage.getDogInDataObjectPackageIdMap().keySet());
        allIds.addAll(dataObjectPackage.getBdoInDataObjectPackageIdMap().keySet());
        allIds.addAll(dataObjectPackage.getPdoInDataObjectPackageIdMap().keySet());
        assertThat(allIds).containsExactlyInAnyOrderElementsOf(expectedIds(allIds.size()));
    }

    private static List<String> expectedIds(int count) {
        return IntStream.range(FIRST_ID, FIRST_ID + count).mapToObj(i -> "ID" + i).collect(Collectors.toList());
    }
}
