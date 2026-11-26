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
package fr.gouv.vitam.tools.sedalib.metadata.namedtype;

import com.fasterxml.jackson.annotation.JsonIgnore;
import fr.gouv.vitam.tools.sedalib.metadata.SEDAMetadata;
import fr.gouv.vitam.tools.sedalib.utils.SEDALibException;
import fr.gouv.vitam.tools.sedalib.xml.SEDAXMLEventReader;
import fr.gouv.vitam.tools.sedalib.xml.SEDAXMLStreamWriter;
import fr.gouv.vitam.tools.sedaschema.SedaVersion;

import javax.xml.stream.XMLStreamException;
import java.util.*;

/**
 * The Class ComplexListType.
 * <p>
 * For abstract SEDA metadata composed with list of other metadata or types
 */
public abstract class ComplexListType extends NamedTypeMetadata implements ComplexListInterface {

    /**
     * The Sub type metadata map map by versions.
     */
    protected static Map<Class<?>, Map<SedaVersion, Map<String, ComplexListMetadataKind>>> subTypeMetadataMapsMap =
        new HashMap<>();

    /**
     * The Sub type expandable map by versions.
     */
    protected static Map<Class<?>, Map<SedaVersion, Boolean>> subTypeNotExpandablesMap = new HashMap<>();

    /**
     * The metadata list.
     */
    protected List<SEDAMetadata> metadataList;

    /**
     * The SEDA version the metadata list is read, written and checked in. Only null between the
     * json deserialization and {@link #restoreSedaVersion(List, SedaVersion)}.
     */
    @JsonIgnore
    private SedaVersion sedaVersion;

    /**
     * Gets the metadata list.
     *
     * @return the metadata list
     */
    public List<SEDAMetadata> getMetadataList() {
        return metadataList;
    }

    /**
     * Sets the metadata list.
     *
     * @param metadataList the new metadata list
     */
    public void setMetadataList(List<SEDAMetadata> metadataList) {
        this.metadataList = metadataList;
    }

    /**
     * Instantiates a new complex list.
     *
     * @param sedaVersion the SEDA version
     * @param elementName the element name
     */
    protected ComplexListType(SedaVersion sedaVersion, String elementName) {
        super(elementName);
        this.sedaVersion = Objects.requireNonNull(sedaVersion, "La version SEDA de la métadonnée est obligatoire");
        this.metadataList = new ArrayList<>();
    }

    /**
     * Instantiates a new complex list for json deserialization, whose SEDA version is then
     * restored by {@link #restoreSedaVersion(List, SedaVersion)}.
     *
     * @param elementName the element name
     */
    protected ComplexListType(String elementName) {
        super(elementName);
        this.metadataList = new ArrayList<>();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @JsonIgnore
    public SedaVersion getSedaVersion() {
        if (sedaVersion == null) throw new IllegalStateException(
            "La métadonnée [" + elementName + "] n'a pas de version SEDA"
        );
        return sedaVersion;
    }

    /**
     * Tells if this metadata can be put in a metadata or a package of a SEDA version.
     *
     * @param sedaVersion the SEDA version
     * @return true if it is of this version, or of none yet, as a json deserialized one
     */
    public boolean isOfVersion(SedaVersion sedaVersion) {
        return (this.sedaVersion == null) || (this.sedaVersion == sedaVersion);
    }

    /**
     * Gives their SEDA version to json deserialized metadata, and to the ones they hold.
     *
     * @param metadataList the metadata
     * @param sedaVersion  the SEDA version of the package holding them
     */
    public static void restoreSedaVersion(List<SEDAMetadata> metadataList, SedaVersion sedaVersion) {
        if (metadataList == null) return;
        for (SEDAMetadata sm : metadataList) {
            if (sm instanceof ComplexListType) {
                ComplexListType complex = (ComplexListType) sm;
                complex.sedaVersion = sedaVersion;
                restoreSedaVersion(complex.metadataList, sedaVersion);
            }
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void toSedaXml(SEDAXMLStreamWriter xmlWriter) throws SEDALibException {
        try {
            xmlWriter.writeStartElement(getXmlElementName());
            toSedaXmlMetadataList(xmlWriter);
            xmlWriter.writeEndElement();
        } catch (XMLStreamException e) {
            throw new SEDALibException("Erreur d'écriture XML dans un élément [" + getXmlElementName() + "]", e);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public LinkedHashMap<String, String> toCsvList() throws SEDALibException {
        return ComplexListInterface.super.toCsvList();
    }

    /**
     * Import the metadata content in XML expected form from the SEDA Manifest.
     *
     * @param xmlReader the SEDAXMLEventReader reading the SEDA manifest
     * @return true, if it finds something convenient, false if not
     * @throws SEDALibException if the XML can't be read or the SEDA scheme is not respected, for example
     */
    public boolean fillFromSedaXml(SEDAXMLEventReader xmlReader) throws SEDALibException {
        try {
            if (xmlReader.nextBlockIfNamed(elementName)) {
                fillFromSedaXmlMetadataList(xmlReader);
                xmlReader.endBlockNamed(elementName);
            } else return false;
        } catch (XMLStreamException | IllegalArgumentException | SEDALibException e) {
            throw new SEDALibException("Erreur de lecture XML dans un élément [" + elementName + "]", e);
        }
        return true;
    }

    /**
     * Checks if the metadata list is closed.
     *
     * @return true, if is not expendable
     */
    @JsonIgnore
    public boolean isNotExpandable() {
        return ComplexListInterface.isNotExpandable(this.getClass(), getSedaVersion());
    }

    /**
     * Gets the metadata map, which link xml element name with metadata class and
     * cardinality.
     *
     * @return the metadata map
     * @throws SEDALibException if the @ComplexListMetadataMap annotated static variable doesn't exist or is badly formed
     */
    @JsonIgnore
    public LinkedHashMap<String, ComplexListMetadataKind> getMetadataMap() throws SEDALibException {
        return (LinkedHashMap<String, ComplexListMetadataKind>) ComplexListInterface.getMetadataMap(
            this.getClass(),
            getSedaVersion()
        );
    }

    /**
     * Gets the metadata map of a class in a SEDA version.
     *
     * @param clazz       the complex list type metadata class
     * @param sedaVersion the SEDA version
     * @return the metadata map
     * @throws SEDALibException if the @ComplexListMetadataMap annotated static variable doesn't exist or is badly formed
     */
    @JsonIgnore
    public static LinkedHashMap<String, ComplexListMetadataKind> getMetadataMap(
        Class<?> clazz,
        SedaVersion sedaVersion
    ) throws SEDALibException {
        return (LinkedHashMap<String, ComplexListMetadataKind>) ComplexListInterface.getMetadataMap(clazz, sedaVersion);
    }
}
