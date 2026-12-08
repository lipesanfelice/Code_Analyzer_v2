# 🤖 Code Analyzer — Inteligência Artificial aplicada à geração automática de testes unitários

Ferramenta web que recebe código-fonte, usa **IA** para analisar riscos e **gerar testes unitários**,
**executa esses testes de verdade** com medição de **cobertura**, **corrige automaticamente** os testes
que falham (*auto-healing*) e entrega **explicações auditáveis** de cada teste.

Desenvolvida como **Trabalho de Conclusão de Curso** do curso de **Sistemas de Informação da
Universidade Federal de Santa Maria (UFSM)**.

[![CI](https://github.com/lipesanfelice/Code_Analyzer_v2/actions/workflows/ci.yml/badge.svg)](https://github.com/lipesanfelice/Code_Analyzer_v2/actions/workflows/ci.yml)

---

## 🎯 Objetivo

- Gerar **casos de teste unitários automaticamente** a partir do código enviado;
- **Priorizar** os testes pelo **risco real** do código (análise prévia feita pela IA);
- Garantir que os testes **compilam e passam**, executando-os e corrigindo-os automaticamente;
- Medir e exibir a **cobertura** de linhas, ramos e métodos, linha a linha;
- Fornecer **explicações textuais** do que cada teste verifica e das **lacunas** restantes.

---

## 🧠 Como funciona

```mermaid
flowchart LR
    A[Código colado,<br/>arquivo ou .zip] --> B[1. Análise<br/>riscos e prioridades]
    B --> C[2. Geração<br/>do arquivo de teste]
    C --> D[3. Execução real<br/>+ cobertura]
    D -->|falhou| E[4. Auto-healing<br/>IA corrige o teste]
    E --> D
    D -->|passou ou<br/>limite de tentativas| F[5. Explicação<br/>e lacunas]
    F --> G[Resultados na web<br/>+ .zip com testes e relatório]
```

1. **Análise** — a IA revisa o arquivo (qualidade, segurança, desempenho) e lista, **por ordem de risco**,
   os comportamentos que mais precisam de testes.
2. **Geração** — a IA escreve o arquivo de testes guiada por essa análise, recebendo também os outros
   arquivos do projeto como contexto e as convenções da linguagem (pacote, nome da classe, bibliotecas permitidas).
3. **Execução** — o teste é compilado e executado em um processo isolado, com tempo limite, e a cobertura é medida.
4. **Auto-healing** — se o teste não compila ou falha, a saída do terminal volta para a IA, que corrige o teste.
   O ciclo se repete até passar ou atingir o limite de tentativas; **a melhor versão obtida é mantida**.
5. **Explicação** — a IA documenta cada teste (o que verifica, qual risco protege) e aponta os cenários ainda não cobertos.

Tudo acontece em segundo plano: a interface acompanha o progresso **em tempo real** (Server-Sent Events).

---

## 🚀 Funcionalidades

- 📤 Envio por **código colado**, **arquivo único** ou **projeto .zip** (com contexto entre arquivos)
- 🧪 Testes **executados de verdade** em Java, Python, JavaScript e Go
- 🔁 **Auto-healing**: correção automática dos testes que falham, guiada pela saída do compilador/terminal
- 📊 **Cobertura** de linhas, ramos e métodos, com o código **colorido linha a linha** (coberta, parcial, não coberta)
- 📝 **Análise de riscos** e **explicação** de cada teste, em português
- ⚡ Progresso em **tempo real**, cancelamento e resultados acessíveis por link
- 📦 Download de um **.zip** com os testes na estrutura de pastas do projeto e um `RELATORIO.md`
- 🔌 **Vários provedores de IA**: Groq, OpenAI, Gemini, OpenRouter, Ollama (local) ou qualquer API compatível com OpenAI
- 🛡️ Proteções contra *zip slip*, *zip bomb*, arquivos binários, laços infinitos e vazamento de segredos para o código executado

### Linguagens

| Linguagem | Testes gerados com | Execução no servidor | Cobertura |
|---|---|---|---|
| **Java** | JUnit 5 + Mockito | ✅ embutida (não requer instalação) | linhas, ramos e métodos (JaCoCo) |
| **Python** | pytest | ✅ se `pytest` estiver instalado | linhas, ramos e funções (se `coverage` estiver instalado) |
| **JavaScript** (.js/.mjs/.cjs) | `node:test` (sem npm) | ✅ se Node.js ≥ 18 estiver instalado | linhas, ramos e funções (Node.js ≥ 22) |
| **Go** | `testing` | ✅ se Go estiver instalado | linhas e funções |
| Kotlin, TypeScript, C#, PHP, Ruby, Rust, C, C++ | framework usual da linguagem | ➖ testes gerados e explicados, sem execução | — |

A página inicial mostra quais linguagens são executadas no servidor em uso.

---

## ▶️ Como executar

**Requisitos:** JDK 21 (o Gradle baixa automaticamente, se necessário) e uma chave de API de um provedor de IA.
A [Groq](https://console.groq.com/keys) oferece uma chave gratuita.

```bash
# Linux / macOS
export IA_API_KEY="sua-chave"
./gradlew bootRun

# Windows (PowerShell)
$env:IA_API_KEY="sua-chave"
.\gradlew.bat bootRun
```

Acesse **http://localhost:8080**.

Para gerar e executar o JAR:

```bash
./gradlew bootJar
java -jar app/build/libs/code-analyzer.jar
```

Para executar testes de Python, JavaScript ou Go, instale as ferramentas correspondentes
(`pip install pytest coverage`, Node.js 22, Go). O log de inicialização informa o que foi detectado.

### Docker

A imagem já inclui Python/pytest, Node.js e Go e executa o código enviado com um usuário sem privilégios:

```bash
docker build -t code-analyzer .
docker run -p 8080:8080 -e IA_API_KEY="sua-chave" code-analyzer
```

---

## ⚙️ Configuração

Todas as opções podem ser definidas por variáveis de ambiente (veja `app/src/main/resources/application.yml`).

| Variável | Padrão | Descrição |
|---|---|---|
| `IA_API_KEY` | — | Chave do provedor de IA (também aceita `GROQ_API_KEY` ou `OPENAI_API_KEY`) |
| `IA_PROVEDOR` | `groq` | `groq`, `openai`, `gemini`, `openrouter` ou `ollama` |
| `IA_MODELO` | padrão do provedor | Ex.: `llama-3.3-70b-versatile`, `gpt-4.1-mini`, `gemini-2.5-flash` |
| `IA_BASE_URL` | do provedor | Endereço de qualquer API compatível com `/chat/completions` da OpenAI |
| `IA_TEMPERATURA` | `0.2` | Criatividade do modelo |
| `IA_TIMEOUT` | `120s` | Tempo limite de cada chamada à IA |
| `IA_GERAR_EXPLICACOES` | `true` | Gera a explicação dos testes ao final |
| `EXECUCAO_HABILITADA` | `true` | Executa os testes gerados (desative em servidores públicos sem isolamento) |
| `EXECUCAO_MAX_TENTATIVAS` | `3` | Execuções por arquivo (1 inicial + correções da IA) |
| `EXECUCAO_TIMEOUT` | `90s` | Tempo limite de cada execução dos testes |
| `ENTRADA_MAX_ARQUIVOS` | `15` | Arquivos analisados por envio (os demais servem de contexto) |
| `UPLOAD_MAX_FILE_SIZE` | `10MB` | Tamanho máximo do upload |
| `JOBS_MAX_CONCORRENTES` | `2` | Análises processadas em paralelo |
| `JOBS_MAX_NA_FILA` | `20` | Análises aguardando na fila |
| `JOBS_TEMPO_DE_VIDA` | `2h` | Por quanto tempo os resultados ficam disponíveis |
| `DIRETORIO_TRABALHO` | pasta temporária | Onde os testes são executados (cada execução é apagada ao final) |
| `PORT` | `8080` | Porta HTTP |

Exemplo com um modelo local, sem chave (Ollama):

```bash
IA_PROVEDOR=ollama IA_MODELO=qwen2.5-coder ./gradlew bootRun
```

---

## 🔌 API

A interface web usa uma API REST que também pode ser chamada por scripts ou pipelines de CI.
Erros seguem o formato [RFC 9457](https://www.rfc-editor.org/rfc/rfc9457) (`application/problem+json`),
com a mensagem em português no campo `detail`.

| Método e caminho | Descrição |
|---|---|
| `GET /api/info` | Versão, IA configurada, linguagens executáveis e limites |
| `POST /api/analises` | Cria uma análise (`multipart/form-data` com `arquivo` **ou** `codigo` + `linguagem` [+ `nome`]; ou JSON) → `202 Accepted` |
| `GET /api/analises/{id}` | Estado e resultados (análise, testes, execução, cobertura, explicação) |
| `GET /api/analises/{id}/eventos` | Progresso em tempo real (Server-Sent Events, com retomada via `Last-Event-ID`) |
| `POST /api/analises/{id}/cancelar` | Cancela a análise |
| `GET /api/analises/{id}/download` | `.zip` com os testes gerados e o `RELATORIO.md` |

```bash
# Envia um projeto e acompanha
curl -F arquivo=@meu-projeto.zip http://localhost:8080/api/analises
curl -N http://localhost:8080/api/analises/<id>/eventos

# Código colado (JSON)
curl -H 'Content-Type: application/json' \
     -d '{"codigo": "public class Soma { int somar(int a, int b) { return a + b; } }", "linguagem": "java"}' \
     http://localhost:8080/api/analises
```

---

## 🛠️ Tecnologias

- **Java 21**, **Spring Boot 3.5**, **Gradle**
- **JUnit 5**, **Mockito** e **JaCoCo** (empacotados na aplicação para executar os testes Java gerados)
- **pytest/coverage.py**, **node:test** e **go test** para as demais linguagens
- Provedores de IA compatíveis com a API OpenAI (**Groq** por padrão)
- Interface em HTML, CSS e JavaScript puros (sem dependências externas; funciona offline e no modo escuro)
- **GitHub Actions** para integração contínua

---

## 📁 Estrutura do projeto

```text
app/src/main/java/br/ufsm/codeanalyzer
├── analise/      pipeline (análise → geração → execução → auto-healing → explicação),
│                 fila de análises, prompts e relatório
├── entrada/      leitura e validação do código enviado (texto, arquivo, .zip)
├── execucao/     executores de teste por linguagem, cobertura e processos com tempo limite
├── ia/           cliente HTTP para provedores compatíveis com a API OpenAI
├── linguagem/    linguagens suportadas e convenções de nomes de testes
├── web/          API REST, eventos em tempo real (SSE) e tratamento de erros
└── config/       configurações (application.yml)
app/src/main/resources/static   interface web (index.html, app.js, estilo.css)
app/src/test/java               testes unitários e de integração
```

---

## ✅ Testes do próprio projeto

```bash
./gradlew test
```

A suíte cobre a leitura de entradas (incluindo *zip slip* e *zip bomb*), o cliente de IA (com servidor HTTP
simulado), os executores reais de cada linguagem, o ciclo completo de auto-healing (com uma IA simulada) e a
API HTTP de ponta a ponta. O relatório de cobertura fica em `app/build/reports/jacoco/test/html/index.html`.
Testes que dependem de Python, Node.js ou Go são ignorados automaticamente quando a ferramenta não está instalada.

---

## 🔒 Segurança

A ferramenta **compila e executa o código enviado pelos usuários**. Medidas adotadas:

- cada execução roda em um processo separado, em uma pasta temporária exclusiva, apagada ao final;
- tempo limite de execução e saída limitada; a entrada padrão é fechada (programas que leem o teclado não travam);
- o processo **não herda as variáveis de ambiente do servidor** (a chave da IA não é repassada ao código executado);
- downloads de dependências ficam desabilitados (Go) e não há instalação de pacotes;
- uploads são validados: tamanho, quantidade de arquivos, total descompactado, caminhos e arquivos binários.

Ainda assim, isso **não é um sandbox completo**: o código executado roda com o mesmo usuário do sistema
operacional que a aplicação e, se for malicioso, pode acessar arquivos, a rede e informações dos processos desse
usuário. Em um servidor público, execute a aplicação em um contêiner descartável e sem segredos além da chave da IA
(veja o `Dockerfile`), use uma chave com limite de gastos, ou desative a execução com `EXECUCAO_HABILITADA=false`.

---

## 📌 Limitações

- Código que depende de bibliotecas externas (Spring, Lombok, pacotes npm/pip, módulos Go) não compila
  isoladamente; nesse caso os testes são gerados e explicados, e a execução é marcada como
  “código não compila isoladamente”.
- A qualidade dos testes depende do modelo de IA escolhido.
- Os resultados ficam em memória e expiram após `JOBS_TEMPO_DE_VIDA` (ou ao reiniciar a aplicação).

---

## 🗒️ Histórico

- **v2.1** — reescrita da arquitetura: o pipeline passa a rodar inteiro dentro da aplicação (sem depender de um
  repositório externo de workflows, SonarCloud ou Codecov); execução real dos testes com JaCoCo em Java e suporte
  a Python, JavaScript e Go; auto-healing completo; progresso em tempo real; nova interface; múltiplos provedores
  de IA; suíte de testes automatizados.
- **v2.0** — arquitetura multi-IA com pipeline em GitHub Actions, SonarCloud e Codecov.

---

## 🎓 Contexto acadêmico

Trabalho de Conclusão de Curso — Sistemas de Informação, Universidade Federal de Santa Maria (UFSM).
