package org.example.web.service;

import org.example.util.ExecutadorTestesCli;
import org.example.util.ExecutadorTestesCli.ResultadoExecucao;
import org.example.util.Prompts;
import org.example.web.ia.ClienteIa;
import org.springframework.stereotype.Service;

@Service
public class GeradorTestesService {

    private static final int MAX_TENTATIVAS_HEALING = 3;
    private final ClienteIa clienteIa;

    public GeradorTestesService(ClienteIa clienteIa) {
        this.clienteIa = clienteIa;
    }

    /**
     * Gera testes unitários e executa um loop de Auto-healing caso ocorram falhas na execução.
     */
    public String gerarEAutoCurarTestes(String codigoUsuario, String linguagem, String diretorioProjeto) {
        // 1. Primeira Geração de Teste pela IA
        String systemPrompt = Prompts.obterPromptSistemaGeracao(linguagem);
        String userPrompt = String.format("Linguagem: %s\n\nCódigo:\n%s", linguagem, codigoUsuario);
        
        String codigoTesteAtual = clienteIa.enviarPrompt(systemPrompt, userPrompt);

        // Se não houver diretório configurado para rodar os testes, retorna apenas o código gerado
        if (diretorioProjeto == null || diretorioProjeto.isBlank()) {
            return codigoTesteAtual;
        }

        // 2. Loop de Auto-Healing (Tentar rodar -> Se falhar -> Pedir correção para a IA)
        for (int tentativa = 1; tentativa <= MAX_TENTATIVAS_HEALING; tentativa++) {
            
            // TODO: Aqui o seu sistema deve salvar 'codigoTesteAtual' temporariamente no disco no diretório do projeto
            
            ResultadoExecucao resultado = ExecutadorTestesCli.executarTestes(diretorioProjeto, linguagem);

            if (resultado.isSucesso()) {
                System.out.printf("Testes em %s PASSARAM com sucesso na tentativa %d!\n", linguagem, tentativa);
                return codigoTesteAtual; // Teste passou!
            }

            System.out.printf("Tentativa %d falhou para %s. Erro detectado no terminal:\n%s\n", 
                    tentativa, linguagem, resultado.getSaidaTerminal());

            // Se ainda houver tentativas, aciona a IA para Auto-Healing
            if (tentativa < MAX_TENTATIVAS_HEALING) {
                String promptHealingSistema = Prompts.obterPromptSistemaAutoHealing(linguagem);
                String promptHealingUsuario = String.format("""
                    Linguagem: %s
                    
                    Código do Teste com Erro:
                    %s
                    
                    Erro do Terminal (Stack Trace):
                    %s
                    
                    Por favor, corrija o teste.
                    """, linguagem, codigoTesteAtual, resultado.getSaidaTerminal());

                codigoTesteAtual = clienteIa.enviarPrompt(promptHealingSistema, promptHealingUsuario);
            }
        }

        return codigoTesteAtual;
    }

    public String gerarTestesParaCodigo(String codigoUsuario, String linguagem, String contextoErros) {
        return gerarEAutoCurarTestes(codigoUsuario, linguagem, null);
    }
}