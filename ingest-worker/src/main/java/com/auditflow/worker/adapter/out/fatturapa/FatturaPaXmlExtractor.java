package com.auditflow.worker.adapter.out.fatturapa;

import com.auditflow.worker.application.InvoiceExtractionException;
import com.auditflow.worker.application.port.out.InvoiceExtractor;
import com.auditflow.worker.domain.invoice.ExtractionSource;
import com.auditflow.worker.domain.invoice.Invoice;
import com.auditflow.worker.domain.invoice.InvoiceLine;
import com.auditflow.worker.domain.invoice.Party;
import com.auditflow.worker.domain.invoice.RawDocument;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

/**
 * Deterministic parser for Italian e-invoices (FatturaPA / FPR12 and FPA12, schema v1.2). No LLM:
 * structured XML is cheaper, faster and exact (ADR 0008).
 *
 * <p>Namespace-agnostic (matches on local names) because senders use different prefixes. Hardened
 * against XXE: DOCTYPE declarations are rejected. For lot invoices (several {@code
 * FatturaElettronicaBody}) only the first body is extracted.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
class FatturaPaXmlExtractor implements InvoiceExtractor {

    static final double CONFIDENCE = 1.0;

    private static final Set<String> XML_TYPES = Set.of("application/xml", "text/xml");
    private static final String ROOT = "FatturaElettronica";

    @Override
    public boolean supports(RawDocument document) {
        String fileName = document.fileName() == null ? "" : document.fileName().toLowerCase(Locale.ROOT);
        return XML_TYPES.contains(document.mimeType()) || fileName.endsWith(".xml");
    }

    @Override
    public Invoice extract(RawDocument document) {
        Element root = parse(document).getDocumentElement();
        if (!ROOT.equals(root.getLocalName())) {
            throw invalid(document, "root element is <" + root.getLocalName() + ">, expected <" + ROOT + ">");
        }
        Element header = required(root, "FatturaElettronicaHeader", document);
        Element body = required(root, "FatturaElettronicaBody", document);
        Element general = required(required(body, "DatiGenerali", document), "DatiGeneraliDocumento", document);
        Element goods = required(body, "DatiBeniServizi", document);

        List<InvoiceLine> lines = children(goods, "DettaglioLinee").stream()
                .map(line -> line(line, document))
                .toList();

        BigDecimal net = BigDecimal.ZERO;
        BigDecimal vat = BigDecimal.ZERO;
        for (Element summary : children(goods, "DatiRiepilogo")) {
            net = net.add(decimal(summary, "ImponibileImporto", document));
            vat = vat.add(decimal(summary, "Imposta", document));
        }
        BigDecimal gross = optionalText(general, "ImportoTotaleDocumento")
                .map(v -> toDecimal(v, "ImportoTotaleDocumento", document))
                .orElse(net.add(vat));

        return new Invoice(
                requiredText(general, "Numero", document),
                optionalText(general, "TipoDocumento").orElse(null),
                date(requiredText(general, "Data", document), document),
                requiredText(general, "Divisa", document),
                party(required(header, "CedentePrestatore", document), document),
                child(header, "CessionarioCommittente")
                        .map(c -> party(c, document))
                        .orElse(null),
                lines,
                net,
                vat,
                gross,
                ExtractionSource.FATTURAPA_XML,
                CONFIDENCE);
    }

    private static Party party(Element role, RawDocument document) {
        Element data = required(role, "DatiAnagrafici", document);
        Optional<Element> vatId = child(data, "IdFiscaleIVA");
        Element registry = required(data, "Anagrafica", document);
        String name = optionalText(registry, "Denominazione")
                .orElseGet(() -> (optionalText(registry, "Nome").orElse("") + " "
                                + optionalText(registry, "Cognome").orElse(""))
                        .trim());
        return new Party(
                name,
                vatId.flatMap(v -> optionalText(v, "IdCodice")).orElse(null),
                optionalText(data, "CodiceFiscale").orElse(null),
                vatId.flatMap(v -> optionalText(v, "IdPaese")).orElse(null));
    }

    private static InvoiceLine line(Element line, RawDocument document) {
        return new InvoiceLine(
                decimal(line, "NumeroLinea", document).intValue(),
                requiredText(line, "Descrizione", document),
                optionalText(line, "Quantita")
                        .map(v -> toDecimal(v, "Quantita", document))
                        .orElse(null),
                decimal(line, "PrezzoUnitario", document),
                decimal(line, "PrezzoTotale", document),
                decimal(line, "AliquotaIVA", document));
    }

    private static Document parse(RawDocument document) {
        try {
            DocumentBuilder builder = secureFactory().newDocumentBuilder();
            builder.setErrorHandler(new DefaultHandler()); // fatal errors throw, nothing printed
            return builder.parse(new ByteArrayInputStream(document.content()));
        } catch (SAXException | IOException e) {
            throw invalid(document, "malformed XML: " + e.getMessage(), e);
        } catch (ParserConfigurationException e) {
            throw new IllegalStateException("XML parser misconfigured", e);
        }
    }

    /** OWASP XXE prevention: no DOCTYPE, no external entities, no XInclude. */
    static DocumentBuilderFactory secureFactory() throws ParserConfigurationException {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);
        return factory;
    }

    private static List<Element> children(Element parent, String localName) {
        List<Element> result = new ArrayList<>();
        NodeList nodes = parent.getChildNodes();
        for (int i = 0; i < nodes.getLength(); i++) {
            Node node = nodes.item(i);
            if (node instanceof Element element && localName.equals(element.getLocalName())) {
                result.add(element);
            }
        }
        return result;
    }

    private static Optional<Element> child(Element parent, String localName) {
        return children(parent, localName).stream().findFirst();
    }

    private static Element required(Element parent, String localName, RawDocument document) {
        return child(parent, localName)
                .orElseThrow(() -> invalid(document, "missing <" + localName + "> in <" + parent.getLocalName() + ">"));
    }

    private static Optional<String> optionalText(Element parent, String localName) {
        return child(parent, localName)
                .map(Element::getTextContent)
                .map(String::trim)
                .filter(s -> !s.isEmpty());
    }

    private static String requiredText(Element parent, String localName, RawDocument document) {
        return optionalText(parent, localName)
                .orElseThrow(() -> invalid(document, "missing <" + localName + "> in <" + parent.getLocalName() + ">"));
    }

    private static BigDecimal decimal(Element parent, String localName, RawDocument document) {
        return toDecimal(requiredText(parent, localName, document), localName, document);
    }

    private static BigDecimal toDecimal(String value, String field, RawDocument document) {
        try {
            return new BigDecimal(value);
        } catch (NumberFormatException e) {
            throw invalid(document, "<" + field + "> is not a number: " + value, e);
        }
    }

    private static LocalDate date(String value, RawDocument document) {
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException e) {
            throw invalid(document, "<Data> is not an ISO date: " + value, e);
        }
    }

    private static InvoiceExtractionException invalid(RawDocument document, String reason) {
        return invalid(document, reason, null);
    }

    private static InvoiceExtractionException invalid(RawDocument document, String reason, Throwable cause) {
        return new InvoiceExtractionException(
                "Document " + document.documentId() + " is not a valid FatturaPA invoice: " + reason, cause);
    }
}
