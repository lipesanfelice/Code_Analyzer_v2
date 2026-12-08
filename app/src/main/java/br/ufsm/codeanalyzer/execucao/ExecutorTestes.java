package br.ufsm.codeanalyzer.execucao;

import br.ufsm.codeanalyzer.entrada.ArquivoFonte;
import br.ufsm.codeanalyzer.entrada.EntradaProjeto;
import br.ufsm.codeanalyzer.linguagem.Linguagem;

import java.nio.file.Path;

/** Compila/executa testes gerados para uma linguagem. */
public interface ExecutorTestes {

    Linguagem linguagem();

    /** Verifica se o executor aceita este arquivo (ex.: JavaScript aceita .js mas não .jsx). */
    default boolean aceita(ArquivoFonte alvo) {
        return alvo.linguagem() == linguagem();
    }

    /** Indica se as ferramentas necessárias estão instaladas nesta máquina. */
    boolean disponivel();

    /** Ferramenta usada (exibida na interface), ex.: "JUnit 5 + JaCoCo". */
    String ferramenta();

    /**
     * Executa o teste.
     *
     * @param diretorio   pasta exclusiva desta execução (vazia)
     * @param projeto     todos os arquivos enviados
     * @param alvo        arquivo testado
     * @param codigoTeste código do teste gerado
     */
    ResultadoExecucao executar(Path diretorio, EntradaProjeto projeto, ArquivoFonte alvo, String codigoTeste);
}
