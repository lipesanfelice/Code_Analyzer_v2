package br.ufsm.codeanalyzer.execucao;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/** Leitura de relatórios no formato XML do JUnit (gerado pelo JUnit Console e pelo pytest). */
final class RelatorioJunit {

    /** Totais do relatório. {@code executados} não inclui testes ignorados (skipped). */
    record Contagem(int executados, int falhas) {
    }

    /** Um elemento {@code <testcase>} do relatório. */
    record Caso(String classe, String nome, Double segundos, CasoTeste.Status status, String mensagem,
                String saidaSistema) {
    }

    private RelatorioJunit() {
    }

    /** Lê um arquivo XML ou todos os XML de um diretório. Vazio se não houver relatório legível. */
    static Optional<Contagem> ler(Path caminho) {
        try {
            List<Document> documentos = documentos(caminho);
            if (documentos.isEmpty()) {
                return Optional.empty();
            }
            int testes = 0;
            int falhas = 0;
            for (Document doc : documentos) {
                NodeList suites = doc.getElementsByTagName("testsuite");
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

    /** Todos os casos de teste do relatório, na ordem em que aparecem. Vazio se não houver relatório legível. */
    static List<Caso> casos(Path caminho) {
        try {
            List<Caso> r = new ArrayList<>();
            for (Document doc : documentos(caminho)) {
                NodeList casos = doc.getElementsByTagName("testcase");
                for (int i = 0; i < casos.getLength(); i++) {
                    r.add(caso((Element) casos.item(i)));
                }
            }
            return r;
        } catch (Exception e) {
            return List.of();
        }
    }

    private static Caso caso(Element e) {
        CasoTeste.Status status = CasoTeste.Status.PASSOU;
        String mensagem = null;
        String saida = null;
        for (Node n = e.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (!(n instanceof Element filho)) {
                continue;
            }
            switch (filho.getTagName()) {
                case "failure" -> {
                    status = CasoTeste.Status.FALHOU;
                    mensagem = mensagem(filho);
                }
                case "error" -> {
                    status = CasoTeste.Status.ERRO;
                    mensagem = mensagem(filho);
                }
                case "skipped" -> {
                    if (status == CasoTeste.Status.PASSOU) {
                        status = CasoTeste.Status.IGNORADO;
                        mensagem = mensagem(filho);
                    }
                }
                case "system-out" -> saida = filho.getTextContent();
                default -> {
                }
            }
        }
        Double segundos;
        try {
            segundos = Double.parseDouble(e.getAttribute("time").trim());
        } catch (NumberFormatException ex) {
            segundos = null;
        }
        return new Caso(e.getAttribute("classname"), e.getAttribute("name"), segundos, status, mensagem, saida);
    }

    /** O atributo {@code message} quando existe; senão o início do texto (rastreamento da pilha). */
    private static String mensagem(Element e) {
        String m = e.getAttribute("message");
        if (!m.isBlank()) {
            return m;
        }
        String texto = e.getTextContent().strip();
        String[] linhas = texto.split("\n");
        return linhas.length <= 15 ? texto : String.join("\n", List.of(linhas).subList(0, 15)) + "\n[…]";
    }

    private static List<Document> documentos(Path caminho) throws Exception {
        List<Path> xmls;
        if (Files.isDirectory(caminho)) {
            try (Stream<Path> arquivos = Files.list(caminho)) {
                xmls = arquivos.filter(p -> p.getFileName().toString().endsWith(".xml")).sorted().toList();
            }
        } else {
            xmls = Files.isRegularFile(caminho) ? List.of(caminho) : List.of();
        }
        DocumentBuilderFactory fabrica = DocumentBuilderFactory.newInstance();
        fabrica.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        fabrica.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        List<Document> r = new ArrayList<>();
        for (Path xml : xmls) {
            try {
                r.add(fabrica.newDocumentBuilder().parse(xml.toFile()));
            } catch (IOException | org.xml.sax.SAXException e) {
                // relatório truncado (ex.: processo interrompido): ignora este arquivo
            }
        }
        return r;
    }

    private static int inteiro(Element e, String atributo) {
        try {
            return Integer.parseInt(e.getAttribute(atributo).trim());
        } catch (NumberFormatException ex) {
            return 0;
        }
    }
}
