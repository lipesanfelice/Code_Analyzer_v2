package br.ufsm.codeanalyzer.execucao;

import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/** Leitura de relatórios no formato XML do JUnit (gerado pelo JUnit Console e pelo pytest). */
final class RelatorioJunit {

    /** Totais do relatório. {@code executados} não inclui testes ignorados (skipped). */
    record Contagem(int executados, int falhas) {
    }

    private RelatorioJunit() {
    }

    /** Lê um arquivo XML ou todos os XML de um diretório. Vazio se não houver relatório legível. */
    static Optional<Contagem> ler(Path caminho) {
        try {
            List<Path> xmls;
            if (Files.isDirectory(caminho)) {
                try (Stream<Path> arquivos = Files.list(caminho)) {
                    xmls = arquivos.filter(p -> p.getFileName().toString().endsWith(".xml")).toList();
                }
            } else {
                xmls = Files.isRegularFile(caminho) ? List.of(caminho) : List.of();
            }
            if (xmls.isEmpty()) {
                return Optional.empty();
            }
            DocumentBuilderFactory fabrica = DocumentBuilderFactory.newInstance();
            fabrica.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            fabrica.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            int testes = 0;
            int falhas = 0;
            for (Path xml : xmls) {
                NodeList suites = fabrica.newDocumentBuilder().parse(xml.toFile()).getElementsByTagName("testsuite");
                for (int i = 0; i < suites.getLength(); i++) {
                    Element suite = (Element) suites.item(i);
                    testes += inteiro(suite, "tests") - inteiro(suite, "skipped");
                    falhas += inteiro(suite, "failures") + inteiro(suite, "errors");
                }
            }
            return Optional.of(new Contagem(testes, falhas));
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    private static int inteiro(Element e, String atributo) {
        try {
            return Integer.parseInt(e.getAttribute(atributo).trim());
        } catch (NumberFormatException ex) {
            return 0;
        }
    }
}
