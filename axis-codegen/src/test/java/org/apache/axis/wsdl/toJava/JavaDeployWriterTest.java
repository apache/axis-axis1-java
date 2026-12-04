/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements. See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership. The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License. You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied. See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */
package org.apache.axis.wsdl.toJava;

import junit.framework.TestCase;
import org.apache.axis.Constants;
import org.apache.axis.constants.Style;
import org.apache.axis.constants.Use;
import org.apache.axis.deployment.wsdd.WSDDArrayMapping;
import org.apache.axis.deployment.wsdd.WSDDConstants;
import org.apache.axis.deployment.wsdd.WSDDDocument;
import org.apache.axis.deployment.wsdd.WSDDException;
import org.apache.axis.deployment.wsdd.WSDDService;
import org.apache.axis.deployment.wsdd.WSDDTypeMapping;
import org.apache.axis.encoding.ser.BeanDeserializerFactory;
import org.apache.axis.encoding.ser.BeanSerializerFactory;
import org.apache.axis.model.wsdd.ArrayMapping;
import org.apache.axis.model.wsdd.Deployment;
import org.apache.axis.model.wsdd.Operation;
import org.apache.axis.model.wsdd.OperationParameter;
import org.apache.axis.model.wsdd.Service;
import org.apache.axis.model.wsdd.TypeMapping;
import org.apache.axis.model.wsdd.WSDDFactory;
import org.apache.axis.model.wsdd.WSDDUtil;
import org.apache.axis.utils.XMLUtils;
import org.w3c.dom.Attr;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;
import org.xml.sax.InputSource;

import javax.xml.namespace.QName;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.io.StringWriter;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Tests that each service in the generated deploy.wsdd declares the namespaces it uses,
 * so that the service can be copied into another WSDD document such as a server-config.wsdd.
 */
public class JavaDeployWriterTest extends TestCase {
    private static final String NAMESPACE = "http://example.com/items";

    private static final String SPECIAL_CHARACTERS =
            "a&b<c>d\"e'f\ng\th\ri \u00e9\u4e2d\uD83D\uDE00";

    /** A minimal server-config.wsdd that services are merged into. */
    private static final String SERVER_CONFIG =
            "<deployment xmlns=\"http://xml.apache.org/axis/wsdd/\""
            + " xmlns:java=\"http://xml.apache.org/axis/wsdd/providers/java\"/>";

    /** Java type of the type mappings in the test deployment. */
    public static class Item {
    }

    /** Java type of a type mapping in the namespace that EMF binds to the prefix "xml-soap". */
    public static class MapItem {
    }

    public void testGeneratedServicesDeclareTheirNamespaces() throws Exception {
        File outputDir = createTempDirectory();
        try {
            Emitter emitter = new Emitter();
            emitter.setServerSide(true);
            emitter.setPackageName("com.example.items");
            emitter.setOutputDir(outputDir.getPath());
            emitter.run(getClass().getResource("items.wsdl").toExternalForm());

            Document document = parse(new File(outputDir, "com/example/items/deploy.wsdd"));
            assertRootDeclaresOnlyItsOwnPrefix(document.getDocumentElement());
            Set resolved = resolveQNamesWithinServices(document);
            assertTrue(resolved.toString(),
                    resolved.contains("service@provider={" + WSDDConstants.URI_WSDD_JAVA + "}RPC"));
            assertTrue(resolved.toString(), resolved.contains("typeMapping@qname={" + NAMESPACE + "}Item"));
            assertTrue(resolved.toString(), resolved.contains("arrayMapping@innerType={" + NAMESPACE + "}Item"));
            assertTrue(resolved.toString(), resolved.contains("operation@returnType={" + NAMESPACE + "}ArrayOfItem"));
            assertTrue(resolved.toString(),
                    resolved.contains("parameter@type={" + Constants.URI_2001_SCHEMA_XSD + "}string"));
            assertTrue(resolved.toString(),
                    resolved.contains("parameter@type={" + Constants.NS_URI_XMLSOAP + "}Map"));
        } finally {
            delete(outputDir);
        }
    }

    /**
     * Reproduces the reported failure: a service copied from deploy.wsdd into another
     * WSDD document could not be deployed because its namespace prefixes were unbound.
     */
    public void testServiceCopiedIntoAnotherDeploymentCanBeDeployed() throws Exception {
        String emfOutput = save(createDeployment());
        try {
            new WSDDDocument(mergeServices(emfOutput));
            fail("Expected the unprocessed EMF output to reproduce the failure");
        } catch (WSDDException e) {
            assertTrue(e.toString(), e.toString().indexOf("Null qualified name") >= 0);
        }

        String localized = JavaDeployWriter.localizeNamespaceDeclarations(emfOutput);
        WSDDService[] services = new WSDDDocument(mergeServices(localized)).getDeployment().getServices();
        assertEquals(1, services.length);
        assertEquals(new QName(WSDDConstants.URI_WSDD_JAVA, "RPC"), services[0].getProviderQName());
        List mappings = services[0].getTypeMappings();
        assertEquals(3, mappings.size());
        WSDDTypeMapping typeMapping = (WSDDTypeMapping) mappings.get(0);
        assertEquals(new QName(NAMESPACE, "Item"), typeMapping.getQName());
        assertEquals(Item.class, typeMapping.getLanguageSpecificType());
        WSDDTypeMapping mapItemMapping = (WSDDTypeMapping) mappings.get(1);
        assertEquals(new QName(Constants.NS_URI_XMLSOAP, "mapItem"), mapItemMapping.getQName());
        assertEquals(MapItem.class, mapItemMapping.getLanguageSpecificType());
        WSDDArrayMapping arrayMapping = (WSDDArrayMapping) mappings.get(2);
        assertEquals(new QName(NAMESPACE, "ArrayOfItem"), arrayMapping.getQName());
        assertEquals(new QName(NAMESPACE, "Item"), arrayMapping.getInnerType());
    }

    public void testContentIsPreserved() throws Exception {
        Deployment deployment = createDeployment();
        Service service = (Service) deployment.getServices().get(0);
        service.setParameter("description", SPECIAL_CHARACTERS);
        service.getNamespaces().add(SPECIAL_CHARACTERS);
        ((Operation) service.getOperations().get(0)).setSoapAction(SPECIAL_CHARACTERS);

        String localized = JavaDeployWriter.localizeNamespaceDeclarations(save(deployment));

        assertRootDeclaresOnlyItsOwnPrefix(parse(localized).getDocumentElement());
        Deployment reloaded = WSDDUtil.load(new InputSource(new StringReader(localized)));
        assertEquals(save(deployment), save(reloaded));
    }

    public void testDescriptorWithoutServicesIsUnchanged() throws Exception {
        String emfOutput = save(WSDDFactory.INSTANCE.createDeployment());
        assertSame(emfOutput, JavaDeployWriter.localizeNamespaceDeclarations(emfOutput));
    }

    /**
     * EMF does not escape namespace URIs, so a WSDL namespace containing '&amp;' results in
     * a malformed deploy.wsdd. It is written unchanged, as before.
     */
    public void testMalformedDescriptorIsUnchanged() {
        String malformed = "<wsdd:deployment xmlns:wsdd=\"http://xml.apache.org/axis/wsdd/\""
                + " xmlns:ns1=\"urn:a&b\"><wsdd:service name=\"Items\"/></wsdd:deployment>";
        assertSame(malformed, JavaDeployWriter.localizeNamespaceDeclarations(malformed));
    }

    /** Creates a deployment with the kind of content that JavaDeployWriter generates. */
    private static Deployment createDeployment() {
        WSDDFactory factory = WSDDFactory.INSTANCE;
        Service service = factory.createService();
        service.setName("Items");
        service.setProvider(new QName(WSDDConstants.URI_WSDD_JAVA, "RPC"));
        service.setStyle(Style.RPC);
        service.setUse(Use.LITERAL);
        service.setParameter("wsdlTargetNamespace", NAMESPACE);
        service.setParameter("allowedMethods", "get");

        TypeMapping typeMapping = factory.createTypeMapping();
        typeMapping.setQname(new QName(NAMESPACE, "Item"));
        typeMapping.setType(new QName(WSDDConstants.URI_WSDD_JAVA, Item.class.getName()));
        typeMapping.setSerializer(BeanSerializerFactory.class.getName());
        typeMapping.setDeserializer(BeanDeserializerFactory.class.getName());
        typeMapping.setEncodingStyle("");
        service.getTypeMappings().add(typeMapping);

        TypeMapping mapItemMapping = factory.createTypeMapping();
        mapItemMapping.setQname(new QName(Constants.NS_URI_XMLSOAP, "mapItem"));
        mapItemMapping.setType(new QName(WSDDConstants.URI_WSDD_JAVA, MapItem.class.getName()));
        mapItemMapping.setSerializer(BeanSerializerFactory.class.getName());
        mapItemMapping.setDeserializer(BeanDeserializerFactory.class.getName());
        mapItemMapping.setEncodingStyle("");
        service.getTypeMappings().add(mapItemMapping);

        ArrayMapping arrayMapping = factory.createArrayMapping();
        arrayMapping.setQname(new QName(NAMESPACE, "ArrayOfItem"));
        arrayMapping.setType(new QName(WSDDConstants.URI_WSDD_JAVA, Item.class.getName() + "[]"));
        arrayMapping.setEncodingStyle("");
        arrayMapping.setInnerType(new QName(NAMESPACE, "Item"));
        service.getArrayMappings().add(arrayMapping);

        Operation operation = factory.createOperation();
        operation.setName("get");
        operation.setQname(new QName(NAMESPACE, "get"));
        operation.setReturnQName(new QName("", "item"));
        operation.setReturnType(new QName(NAMESPACE, "Item"));
        OperationParameter parameter = factory.createOperationParameter();
        parameter.setQname(new QName("", "name"));
        parameter.setType(new QName(Constants.URI_2001_SCHEMA_XSD, "string"));
        operation.getParameters().add(parameter);
        service.getOperations().add(operation);

        Deployment deployment = factory.createDeployment();
        deployment.getServices().add(service);
        return deployment;
    }

    /** Copies the services of a deployment descriptor into a minimal server-config.wsdd. */
    private static Document mergeServices(String wsdd) throws Exception {
        Document source = parse(wsdd);
        Document target = parse(SERVER_CONFIG);
        for (Node child = source.getDocumentElement().getFirstChild(); child != null;
                child = child.getNextSibling()) {
            if (child.getNodeType() == Node.ELEMENT_NODE) {
                target.getDocumentElement().appendChild(target.importNode(child, true));
            }
        }
        return target;
    }

    private static void assertRootDeclaresOnlyItsOwnPrefix(Element root) {
        NamedNodeMap attributes = root.getAttributes();
        for (int i = 0; i < attributes.getLength(); i++) {
            Attr attribute = (Attr) attributes.item(i);
            if (Constants.NS_URI_XMLNS.equals(attribute.getNamespaceURI())) {
                assertEquals(attribute.getName(), root.getPrefix(), attribute.getLocalName());
            }
        }
    }

    /**
     * Resolves the QName-valued attributes of each service using only the namespace
     * declarations within the service, and checks that they resolve as in the whole document.
     *
     * @return the resolved attributes, formatted as <code>element@attribute={namespace}localPart</code>
     */
    private static Set resolveQNamesWithinServices(Document document) {
        Set resolved = new HashSet();
        for (Node service = document.getDocumentElement().getFirstChild(); service != null;
                service = service.getNextSibling()) {
            if (service.getNodeType() == Node.ELEMENT_NODE) {
                resolveQNames((Element) service, (Element) service, resolved);
            }
        }
        return resolved;
    }

    private static void resolveQNames(Element element, Element service, Set resolved) {
        NamedNodeMap attributes = element.getAttributes();
        for (int i = 0; i < attributes.getLength(); i++) {
            Attr attribute = (Attr) attributes.item(i);
            String value = attribute.getValue();
            int colon = value.indexOf(':');
            if (colon > 0 && !Constants.NS_URI_XMLNS.equals(attribute.getNamespaceURI())) {
                String prefix = value.substring(0, colon);
                String namespace = XMLUtils.getNamespace(prefix, element);
                if (namespace != null) {
                    String name = element.getLocalName() + "@" + attribute.getName();
                    assertEquals(name + "=" + value, namespace, XMLUtils.getNamespace(prefix, element, service));
                    resolved.add(name + "={" + namespace + "}" + value.substring(colon + 1));
                }
            }
        }
        for (Node child = element.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child.getNodeType() == Node.ELEMENT_NODE) {
                resolveQNames((Element) child, service, resolved);
            }
        }
    }

    private static String save(Deployment deployment) throws IOException {
        StringWriter writer = new StringWriter();
        WSDDUtil.save(deployment, writer);
        return writer.toString();
    }

    private static Document parse(String xml) throws Exception {
        return XMLUtils.newDocument(new InputSource(new StringReader(xml)));
    }

    private static Document parse(File file) throws Exception {
        InputStream in = new FileInputStream(file);
        try {
            return XMLUtils.newDocument(in);
        } finally {
            in.close();
        }
    }

    private static File createTempDirectory() throws IOException {
        File directory = File.createTempFile("JavaDeployWriterTest", "");
        if (!directory.delete() || !directory.mkdir()) {
            throw new IOException("Unable to create " + directory);
        }
        return directory;
    }

    private static void delete(File file) {
        File[] children = file.listFiles();
        if (children != null) {
            for (int i = 0; i < children.length; i++) {
                delete(children[i]);
            }
        }
        file.delete();
    }
}
