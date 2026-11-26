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

import fr.gouv.vitam.tools.resip.event.EventBus;
import fr.gouv.vitam.tools.resip.event.SedaVersionChangedEvent;
import fr.gouv.vitam.tools.sedalib.utils.digest.DigestComputer;
import fr.gouv.vitam.tools.sedaschema.SedaVersion;
import org.apache.commons.lang3.StringUtils;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The Class CreationContext.
 */
public class TreatmentParameters {

    // general elements
    /**
     * The format by category map.
     */
    LinkedHashMap<String, List<String>> formatByCategoryMap = new LinkedHashMap<>();

    /**
     * The maximum duplicates aggregation number.
     */
    int dupMax;

    /**
     * The SEDA2 subversion.
     */
    SedaVersion sedaVersion;

    /**
     * The preference key of the digest algorithm of the new works.
     */
    public static final String DIGEST_ALGORITHM_PREF = "treatmentParameters.digestAlgorithm";

    /**
     * The digest algorithm of the new works. An opened work keeps the algorithm of its package.
     */
    String digestAlgorithm = DigestComputer.DEFAULT_ALGORITHM;

    /**
     * Gets the digest algorithm of the new works from the preferences, without instantiating the
     * treatment parameters (which publishes the SEDA version).
     *
     * @param preferences the prefs
     * @return the digest algorithm, the default one if not set
     */
    public static String digestAlgorithmOf(Preferences preferences) {
        String algorithm = preferences.getPrefProperties().getProperty(DIGEST_ALGORITHM_PREF, null);
        return (algorithm == null) || algorithm.isBlank()
            ? DigestComputer.DEFAULT_ALGORITHM
            : DigestComputer.canonicalName(algorithm);
    }

    /**
     * Instantiates a new creation context.
     */
    public TreatmentParameters() {
        EventBus.subscribe(SedaVersionChangedEvent.class, event -> {
            if (event.getNewVersion() != null) this.sedaVersion = event.getNewVersion();
        });
    }

    private String canonizeCategoryName(String category) {
        return StringUtils.stripAccents(category).replaceAll("[^A-Za-z0-9]", "");
    }

    /**
     * Instantiates a new creation context.
     *
     * @param preferences the prefs
     */
    public TreatmentParameters(Preferences preferences) {
        EventBus.subscribe(SedaVersionChangedEvent.class, event -> {
            if (event.getNewVersion() != null) this.sedaVersion = event.getNewVersion();
        });

        final String categoriesString = preferences
            .getPrefProperties()
            .getProperty("treatmentParameters.categoriesList", null);

        if (categoriesString != null) {
            List<String> categoryList = Arrays.asList(categoriesString.split("\\|"));
            categoryList.replaceAll(String::trim);
            formatByCategoryMap = new LinkedHashMap<>();
            for (String category : categoryList) {
                String formatsString = preferences
                    .getPrefProperties()
                    .getProperty("treatmentParameters.categories." + canonizeCategoryName(category), "");
                List<String> formatList = Arrays.asList(formatsString.split("\\|"));
                formatList.replaceAll(String::trim);
                formatByCategoryMap.put(category, formatList);
            }
        }

        try {
            dupMax = Integer.parseInt(
                preferences.getPrefProperties().getProperty("treatmentParameters.dupMax", "1000")
            );
        } catch (NumberFormatException e) {
            dupMax = 1000;
        }

        digestAlgorithm = digestAlgorithmOf(preferences);

        final String defaultConfiguredSedaVersion = SedaVersion.V2_1.toString();
        final String configuredSedaVersion = preferences
            .getPrefProperties()
            .getProperty("treatmentParameters.seda2Version", defaultConfiguredSedaVersion);

        EventBus.publish(new SedaVersionChangedEvent(parseSedaVersion(configuredSedaVersion)));
    }

    /**
     * Put in preferences the values specific of this class.
     *
     * @param preferences the prefs
     */
    public void toPrefs(Preferences preferences) {
        preferences
            .getPrefProperties()
            .setProperty("treatmentParameters.categoriesList", String.join("|", formatByCategoryMap.keySet()));
        for (Map.Entry<String, List<String>> e : formatByCategoryMap.entrySet()) {
            preferences
                .getPrefProperties()
                .setProperty(
                    "treatmentParameters.categories." + canonizeCategoryName(e.getKey()),
                    String.join("|", e.getValue())
                );
        }
        preferences.getPrefProperties().setProperty("treatmentParameters.dupMax", Integer.toString(dupMax));
        preferences.getPrefProperties().setProperty(DIGEST_ALGORITHM_PREF, getDigestAlgorithm());
        preferences
            .getPrefProperties()
            .setProperty(
                "treatmentParameters.seda2Version",
                (sedaVersion == null ? SedaVersion.V2_1 : sedaVersion).toString()
            );
    }

    /**
     * Sets the default prefs.
     */
    public void setDefaultPrefs() {
        formatByCategoryMap = new LinkedHashMap<>();

        formatByCategoryMap.put(
            "Base de données (access,filemaker...)",
            Arrays.asList(
                "fmt/161",
                "fmt/194",
                "fmt/275",
                "fmt/995",
                "fmt/1196",
                "x-fmt/1",
                "x-fmt/8",
                "x-fmt/9",
                "x-fmt/10",
                "x-fmt/66",
                "x-fmt/238",
                "x-fmt/239",
                "x-fmt/240",
                "x-fmt/241",
                "x-fmt/318",
                "x-fmt/319"
            )
        );
        formatByCategoryMap.put("Chiffré", Arrays.asList("fmt/494", "fmt/754", "fmt/755"));
        formatByCategoryMap.put(
            "Compressé (zip,tar...)",
            Arrays.asList("fmt/484", "x-fmt/263", "x-fmt/265", "x-fmt/266", "x-fmt/268")
        );
        formatByCategoryMap.put(
            "Dessin (svg,odg,autocad...)",
            Arrays.asList(
                "fmt/21",
                "fmt/22",
                "fmt/23",
                "fmt/24",
                "fmt/25",
                "fmt/26",
                "fmt/27",
                "fmt/28",
                "fmt/29",
                "fmt/30",
                "fmt/31",
                "fmt/32",
                "fmt/33",
                "fmt/34",
                "fmt/35",
                "fmt/36"
            )
        );
        formatByCategoryMap.put(
            "Exécutable",
            Arrays.asList("fmt/688", "fmt/689", "fmt-899", "fmt/900", "x-fmt/409", "x-fmt/410", "x-fmt/411")
        );
        formatByCategoryMap.put(
            "HTML",
            Arrays.asList("fmt/96", "fmt/97", "fmt/98", "fmt/99", "fmt/100", "fmt/101", "fmt/102", "fmt/103", "fmt/471")
        );
        formatByCategoryMap.put(
            "Image (jpg,jpg2000,tiff...)",
            Arrays.asList(
                "fmt/3",
                "fmt/4",
                "fmt/11",
                "fmt/12",
                "fmt/13",
                "fmt/41",
                "fmt/42",
                "fmt/43",
                "fmt/44",
                "fmt/150",
                "fmt/156",
                "fmt/353",
                "fmt/463",
                "fmt/529",
                "fmt/645",
                "x-fmt/387",
                "x-fmt/390",
                "x-fmt/391",
                "x-fmt/392",
                "x-fmt/398"
            )
        );
        formatByCategoryMap.put(
            "Messagerie (mbox,pst,eml...)",
            Arrays.asList("fmt/278", "fmt/720", "fmt/950", "x-fmt/248", "x-fmt/249", "x-fmt/430")
        );
        formatByCategoryMap.put(
            "Pdf",
            Arrays.asList(
                "fmt/14",
                "fmt/15",
                "fmt/16",
                "fmt/17",
                "fmt/18",
                "fmt/19",
                "fmt/20",
                "fmt/95",
                "fmt/144",
                "fmt/145",
                "fmt/146",
                "fmt/147",
                "fmt/148",
                "fmt/157",
                "fmt/158",
                "fmt/276",
                "fmt/354",
                "fmt/476",
                "fmt/477",
                "fmt/478",
                "fmt/479",
                "fmt/480",
                "fmt/481",
                "fmt/488",
                "fmt/489",
                "fmt/490",
                "fmt/491",
                "fmt/492",
                "fmt/493",
                "fmt/1129"
            )
        );
        formatByCategoryMap.put(
            "Présentation (ppt,pptx,odp...)",
            Arrays.asList(
                "fmt/125",
                "fmt/126",
                "fmt/138",
                "fmt/179",
                "fmt/181",
                "fmt/215",
                "fmt/292",
                "fmt/293",
                "x-fmt/88"
            )
        );
        formatByCategoryMap.put(
            "Son (wave,mp3...)",
            Arrays.asList(
                "fmt/1",
                "fmt/2",
                "fmt/6",
                "fmt/132",
                "fmt/134",
                "fmt/141",
                "fmt/142",
                "fmt/527",
                "fmt/703",
                "fmt/704",
                "fmt/705",
                "fmt/706",
                "fmt/707",
                "fmt/708",
                "fmt/709",
                "fmt/710",
                "fmt/711"
            )
        );
        formatByCategoryMap.put("Structuré (XML,json)", Arrays.asList("fmt/101", "fmt/817", "fmt/880"));
        formatByCategoryMap.put(
            "Tableur (csv,xls,xlsx,ods...)",
            Arrays.asList(
                "fmt/55",
                "fmt/56",
                "fmt/57",
                "fmt/59",
                "fmt/61",
                "fmt/62",
                "fmt/137",
                "fmt/175",
                "fmt/176",
                "fmt/177",
                "fmt/214",
                "fmt/294",
                "fmt/295",
                "fmt/445",
                "x-fmt/18"
            )
        );
        formatByCategoryMap.put(
            "Texte (doc,docx,odt...)",
            Arrays.asList(
                "fmt/37",
                "fmt/38",
                "fmt/39",
                "fmt/40",
                "fmt/45",
                "fmt/50",
                "fmt/51",
                "fmt/52",
                "fmt/53",
                "fmt/136",
                "fmt/258",
                "fmt/290",
                "fmt/291",
                "fmt/412",
                "fmt/609",
                "fmt/754",
                "x-fmt/42",
                "x-fmt/43",
                "x-fmt/44",
                "x-fmt/64",
                "x-fmt/65",
                "x-fmt/273",
                "x-fmt/274",
                "x-fmt/275",
                "x-fmt/276",
                "x-fmt/393",
                "x-fmt/394"
            )
        );
        formatByCategoryMap.put("Texte brut", List.of("x-fmt/111"));
        formatByCategoryMap.put(
            "Video (avi,mov,mpeg,mp4...)",
            Arrays.asList(
                "fmt/5",
                "fmt/199",
                "fmt/569",
                "fmt/640",
                "fmt/649",
                "fmt/797",
                "x-fmt/384",
                "x-fmt/385",
                "x-fmt/386"
            )
        );
        formatByCategoryMap.put("Non connu", List.of("UNKNOWN"));
        formatByCategoryMap.put("Autres...", List.of("Other"));
        dupMax = 1000;
        sedaVersion = SedaVersion.V2_1;
        digestAlgorithm = DigestComputer.DEFAULT_ALGORITHM;
    }

    /**
     * Gets the digest algorithm of the new works.
     *
     * @return the digest algorithm
     */
    public String getDigestAlgorithm() {
        return (digestAlgorithm == null) || digestAlgorithm.isBlank()
            ? DigestComputer.DEFAULT_ALGORITHM
            : digestAlgorithm;
    }

    /**
     * Sets the digest algorithm of the new works: any one, even one Vitam doesn't accept, to build
     * erroneous packages for testing (see {@link DigestComputer#getAlgorithmWarnings}).
     *
     * @param digestAlgorithm the digest algorithm, the default one if null or blank
     */
    public void setDigestAlgorithm(String digestAlgorithm) {
        this.digestAlgorithm = (digestAlgorithm == null) || digestAlgorithm.isBlank()
            ? DigestComputer.DEFAULT_ALGORITHM
            : DigestComputer.canonicalName(digestAlgorithm);
    }

    // Getters and setters

    /**
     * Gets the format by category map.
     *
     * @return the format by category map
     */
    public LinkedHashMap<String, List<String>> getFormatByCategoryMap() {
        return formatByCategoryMap;
    }

    /**
     * Sets the format by category map.
     *
     * @param formatByCategoryMap the format by category map
     */
    public void setFormatByCategoryMap(LinkedHashMap<String, List<String>> formatByCategoryMap) {
        this.formatByCategoryMap = formatByCategoryMap;
    }

    /**
     * Gets duplicates maximum aggregation number.
     *
     * @return the dup max
     */
    public int getDupMax() {
        return dupMax;
    }

    /**
     * Sets duplicates maximum aggregation number.
     *
     * @param dupMax the dup max
     */
    public void setDupMax(int dupMax) {
        this.dupMax = dupMax;
    }

    /**
     * Gets seda version.
     *
     * @return the seda2 version
     */
    public SedaVersion getSedaVersion() {
        return sedaVersion;
    }

    /**
     * Sets seda2 version.
     *
     * @param version the seda2 version
     */
    public void setSedaVersion(SedaVersion version) {
        this.sedaVersion = version;
    }

    private SedaVersion parseSedaVersion(String version) {
        // the minor alone ("3") is accepted too, and an unknown version falls back to the 2.1
        for (SedaVersion allowedVersion : SedaVersion.values()) {
            if (
                allowedVersion.toString().equals(version) || Integer.toString(allowedVersion.getMinor()).equals(version)
            ) return allowedVersion;
        }
        return SedaVersion.V2_1;
    }
}
