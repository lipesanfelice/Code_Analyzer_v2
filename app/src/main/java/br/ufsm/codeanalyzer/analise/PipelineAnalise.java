package br.ufsm.codeanalyzer.analise;

import br.ufsm.codeanalyzer.config.AppProperties;
import br.ufsm.codeanalyzer.entrada.ArquivoFonte;
import br.ufsm.codeanalyzer.execucao.Arquivos;
import br.ufsm.codeanalyzer.execucao.ExecutorTestes;
import br.ufsm.codeanalyzer.execucao.ResultadoExecucao;
import br.ufsm.codeanalyzer.execucao.Situacao;
import br.ufsm.codeanalyzer.ia.ClienteIa;
import br.ufsm.codeanalyzer.ia.ExtratorCodigo;
import br.ufsm.codeanalyzer.ia.IaException;
import br.ufsm.codeanalyzer.linguagem.ConvencoesTeste;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CancellationException;

/**
 * Processa uma análise, arquivo por arquivo:
 *
 * <ol>
 *   <li><b>Análise</b>: a IA revisa o código e lista as prioridades de teste por risco.</li>
 *   <li><b>Geração</b>: a IA escreve o arquivo de testes guiada por essa análise.</li>
 *   <li><b>Execução</b>: os testes são compilados e executados de verdade, com medição de cobertura.</li>
 *   <li><b>Auto-healing</b>: se falharem, a saída do terminal volta para a IA corrigir o teste,
 *       até o limite de tentativas. A melhor versão obtida é mantida.</li>
 *   <li><b>Explicação</b>: a IA documenta o que cada teste verifica e as lacunas restantes.</li>
 * </ol>
 */
@Component
public class PipelineAnalise {

    private static final Logger log = LoggerFactory.getLogger(PipelineAnalise.class);

    private final ClienteIa ia;
    private final List<ExecutorTestes> executores;
    private final AppProperties props;

    public PipelineAnalise(ClienteIa ia, List<ExecutorTestes> executores, AppProperties props) {
        this.ia = ia;
        this.executores = executores;
        this.props = props;
    }

    /** Executor capaz de rodar os testes do arquivo, se houver. */
    public Optional<ExecutorTestes> executorPara(ArquivoFonte alvo) {
        return executores.stream().filter(e -> e.aceita(alvo)).findFirst();
    }

    public List<ExecutorTestes> executores() {
        return executores;
    }

    public void processar(Analise analise, Path diretorio) {
        analise.iniciar();
        try {
            for (int i = 0; i < analise.quantidadeArquivos(); i++) {
                verificarCancelamento(analise);
                try {
                    processarArquivo(analise, i, diretorio.resolve("arquivo-" + (i + 1)));
                } catch (IaException e) {
                    verificarCancelamento(analise);
                    analise.falharArquivo(i, e.getMessage());
                    if (e.fatal()) {
                        analise.falhar(e.getMessage());
                        return;
                    }
                } catch (CancellationException e) {
                    throw e;
                } catch (RuntimeException e) {
                    log.error("Erro inesperado ao processar o arquivo {} da análise {}", i, analise.id(), e);
                    analise.falharArquivo(i, "Erro inesperado: " + e.getMessage());
                }
            }
            analise.concluir();
        } catch (CancellationException e) {
            analise.marcarCancelada();
        } catch (RuntimeException e) {
            log.error("Erro inesperado na análise {}", analise.id(), e);
            analise.falhar("Erro inesperado: " + e.getMessage());
        }
    }

    private void processarArquivo(Analise analise, int i, Path diretorio) {
        ArquivoFonte alvo = analise.alvo(i);
        String nome = alvo.caminho();

        analise.etapa(i, EtapaArquivo.ANALISANDO, "Analisando " + nome + " (qualidade, segurança e riscos)…");
        String textoAnalise = ia.completar(Prompts.sistemaAnalise(alvo.linguagem()), Prompts.usuarioAnalise(alvo));
        analise.definirAnalise(i, textoAnalise.strip());
        verificarCancelamento(analise);

        analise.etapa(i, EtapaArquivo.GERANDO, "Gerando testes para " + nome + "…");
        String codigo = extrairCodigo(ia.completar(Prompts.sistemaGeracao(alvo.linguagem()),
                Prompts.usuarioGeracao(alvo, analise.projeto(), textoAnalise)));
        analise.definirTeste(i, codigo, ConvencoesTeste.nomeArquivoTeste(alvo, codigo));
        verificarCancelamento(analise);

        Optional<ExecutorTestes> executor = executorPara(alvo);
        ResultadoExecucao resultado;
        if (!props.execucao().habilitada()) {
            resultado = ResultadoExecucao.naoExecutado("A execução dos testes está desabilitada neste servidor.");
        } else if (executor.isEmpty()) {
            resultado = ResultadoExecucao.naoExecutado("Ainda não há executor para " + alvo.linguagem().nome()
                    + ": o teste foi gerado, mas não foi executado.");
        } else if (!executor.get().disponivel()) {
            resultado = ResultadoExecucao.naoExecutado("As ferramentas de " + alvo.linguagem().nome()
                    + " (" + executor.get().ferramenta() + ") não estão instaladas neste servidor.");
        } else {
            Melhor melhor = executarComAutoHealing(analise, i, executor.get(), codigo, diretorio);
            resultado = melhor.resultado();
            codigo = melhor.codigo();
            analise.definirTeste(i, codigo, ConvencoesTeste.nomeArquivoTeste(alvo, codigo));
        }
        analise.definirExecucao(i, resultado, executor.map(ExecutorTestes::ferramenta).orElse(null));

        if (props.ia().gerarExplicacoes()) {
            analise.etapa(i, EtapaArquivo.EXPLICANDO, "Explicando os testes de " + nome + "…");
            String resumo = resultado.situacao() == Situacao.NAO_EXECUTADO ? null : resultado.resumo();
            String explicacao = ia.completar(Prompts.sistemaExplicacao(), Prompts.usuarioExplicacao(alvo, codigo, resumo));
            analise.definirExplicacao(i, explicacao.strip());
        }
        analise.concluirArquivo(i);
    }

    private record Melhor(ResultadoExecucao resultado, String codigo) {
    }

    private Melhor executarComAutoHealing(Analise analise, int i, ExecutorTestes executor, String codigoInicial, Path base) {
        ArquivoFonte alvo = analise.alvo(i);
        int max = props.execucao().maxTentativas();
        String codigo = codigoInicial;
        Melhor melhor = null;
        for (int tentativa = 1; tentativa <= max; tentativa++) {
            verificarCancelamento(analise);
            analise.etapa(i, EtapaArquivo.EXECUTANDO, "Executando os testes de " + alvo.caminho()
                    + " (tentativa " + tentativa + " de " + max + ")…");
            ResultadoExecucao r = executarEmDiretorioTemporario(executor, base.resolve("tentativa-" + tentativa), analise, alvo, codigo);
            analise.registrarTentativa(i, new Tentativa(tentativa, r.situacao(), r.resumo(), r.saida()));
            if (melhor == null || pontuacao(r) >= pontuacao(melhor.resultado())) {
                melhor = new Melhor(r, codigo);
            }
            if (r.sucesso() || !r.situacao().corrigivel() || tentativa == max) {
                break;
            }
            verificarCancelamento(analise);
            analise.etapa(i, EtapaArquivo.CORRIGINDO, "Os testes falharam; a IA está corrigindo o arquivo de teste (auto-healing)…");
            codigo = extrairCodigo(ia.completar(Prompts.sistemaCorrecao(alvo.linguagem()),
                    Prompts.usuarioCorrecao(alvo, codigo, r.saida())));
        }
        return melhor;
    }

    private ResultadoExecucao executarEmDiretorioTemporario(ExecutorTestes executor, Path dir, Analise analise,
                                                         ArquivoFonte alvo, String codigo) {
        try {
            Files.createDirectories(dir);
            return executor.executar(dir, analise.projeto(), alvo, codigo);
        } catch (IOException e) {
            return ResultadoExecucao.naoExecutado("Falha ao criar o diretório de execução: " + e.getMessage());
        } catch (RuntimeException e) {
            log.error("Erro no executor {}", executor.getClass().getSimpleName(), e);
            return ResultadoExecucao.naoExecutado("Erro interno ao executar os testes: " + e.getMessage());
        } finally {
            Arquivos.apagar(dir);
        }
    }

    /**
     * Ordena os resultados para escolher a melhor versão do teste: aprovado &gt; reprovado (mais
     * testes passando é melhor) &gt; tempo esgotado &gt; erro de compilação.
     */
    static double pontuacao(ResultadoExecucao r) {
        return switch (r.situacao()) {
            case APROVADO -> 5;
            case REPROVADO -> {
                Integer exec = r.testesExecutados();
                Integer falhas = r.testesFalharam();
                yield exec == null || exec == 0 || falhas == null ? 3 : 3 + (double) (exec - falhas) / exec;
            }
            case TEMPO_ESGOTADO -> 2;
            case ERRO_COMPILACAO -> 1;
            case FONTE_NAO_COMPILA, NAO_EXECUTADO -> 0;
        };
    }

    private static String extrairCodigo(String resposta) {
        String codigo = ExtratorCodigo.extrair(resposta);
        if (codigo.isBlank()) {
            throw new IaException("A IA não retornou nenhum código de teste.");
        }
        return codigo;
    }

    private static void verificarCancelamento(Analise analise) {
        if (analise.cancelamentoSolicitado() || Thread.currentThread().isInterrupted()) {
            throw new CancellationException();
        }
    }
}
