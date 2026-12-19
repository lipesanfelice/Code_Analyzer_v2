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
- 📈 Aba **Métricas** com gráficos de métricas de software de cada arquivo, calculadas sem IA e em todas as
  linguagens: linhas de código, complexidade ciclomática por função, aninhamento, parâmetros, Halstead
  (volume, dificuldade, esforço, bugs estimados), índice de manutenibilidade e, quando há cobertura, o gráfico
  **complexidade × cobertura** com o risco CRAP de cada função
- ⚡ Progresso em **tempo real**, cancelamento e resultados acessíveis por link
- ▶️ Aba **Executar testes**: rode novamente **todos os testes** ou **apenas os escolhidos**, e veja o resultado
  de cada teste (passou, falhou, ignorado), a duração, a mensagem de falha, a saída do terminal e a cobertura
- 📦 Download de um **.zip** com os testes na estrutura de pastas do projeto e um `RELATORIO.md`
- 🏠 **IA local e gratuita** com o [Ollama](https://ollama.com): sem chave de API, sem limite de uso e sem enviar o
  código para fora do computador
- 🔌 Também funciona com **Groq, OpenAI, Gemini, OpenRouter** ou qualquer API compatível com a da OpenAI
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

### Jeito mais fácil: um comando (recomendado)

Não precisa de Git nem de baixar nada antes. Copie o comando do seu sistema, cole e aperte Enter:

**Windows** — abra o **PowerShell** (menu Iniciar → digite “PowerShell”) e cole:

```powershell
irm https://raw.githubusercontent.com/lipesanfelice/Code_Analyzer_v2/main/baixar.ps1 | iex
```

**Linux / macOS** — abra o **Terminal** e cole:

```bash
curl -fsSL https://raw.githubusercontent.com/lipesanfelice/Code_Analyzer_v2/main/baixar.sh | bash
```

O comando baixa o programa **já compilado** para a pasta `CodeAnalyzer` da sua pasta pessoal, instala tudo o
que falta (Java, Python, Node.js, Go, Ollama e o modelo de IA — veja a tabela abaixo), cria um **atalho
“Code Analyzer”** e abre o programa no navegador. A instalação pode fazer algumas perguntas e demorar alguns
minutos na primeira vez, principalmente pelo download do modelo de IA.

**Nas próximas vezes, basta abrir o atalho “Code Analyzer”** (Área de Trabalho e menu Iniciar no Windows; menu de
aplicativos no Linux; Mesa no macOS). Para **atualizar** o programa, rode o mesmo comando de novo: as
configurações e as ferramentas já instaladas são mantidas.

### Com o projeto clonado

Se você já tem o código (`git clone`), dois executáveis na raiz do projeto fazem tudo:

| | Windows | Linux / macOS |
|---|---|---|
| **Abrir o programa** | dê dois cliques em `iniciar.bat` | `./iniciar.sh` |
| Reinstalar ou mudar opções | dê dois cliques em `instalar.bat` | `./instalar.sh` |

Na **primeira vez**, o `iniciar` chama o instalador sozinho; depois, só abre o programa.

O **instalador** verifica o que já existe na máquina e instala apenas o que falta:

| Ferramenta | Para quê | Como é instalada |
|---|---|---|
| JDK 21 (Eclipse Temurin) | servidor e testes Java | baixada para `.ferramentas/jdk` |
| Python 3 + pytest + coverage.py | testes Python | Python pelo sistema (winget/apt/dnf/pacman/zypper/Homebrew); pytest e coverage em `.ferramentas/python` |
| Node.js 22 | testes JavaScript | baixado para `.ferramentas/node` |
| Go | testes Go | baixado para `.ferramentas/go` |
| **Ollama** + modelo `qwen2.5-coder` | a IA, rodando no próprio computador | Ollama pelo instalador oficial (winget no Windows, Homebrew no macOS, script do ollama.com no Linux); o modelo com `ollama pull` |

Os downloads vêm dos sites oficiais e têm o **checksum SHA-256 conferido**. Tudo fica dentro da pasta
`.ferramentas/` do projeto: não é preciso ser administrador (exceto para instalar o Python, se ele não existir,
e o Ollama no Linux) e, para desinstalar, basta apagar a pasta. Por fim, o instalador compila o programa,
escolhe o modelo de IA pela memória do computador (veja [IA local com o Ollama](#-ia-local-com-o-ollama)),
baixa esse modelo uma única vez e grava a escolha no arquivo `.env`. Se você não quiser o Ollama, ele oferece
usar uma chave gratuita da [Groq](https://console.groq.com/keys) no lugar. Ele também cria o atalho
“Code Analyzer”.

O **inicializador** coloca essas ferramentas no `PATH`, mostra quais linguagens serão executadas, **abre o
Ollama** se ele ainda não estiver rodando (e o fecha ao sair), avisa se o modelo não foi baixado, recompila o
programa se o código mudou, inicia o servidor (se a porta 8080 estiver ocupada, usa a próxima livre) e abre o
navegador. Para encerrar, pressione **Ctrl+C** (ou feche a janela, no Windows).

Opções: `instalar.sh --sim` (sem perguntas), `--ollama` (troca para o Ollama um `.env` que usava outro provedor),
`--sem-ia`, `--sem-compilar`, `--sem-atalho`; `iniciar.sh --porta 9090`, `--sem-navegador`.
No Windows: `instalar.bat -Sim -Ollama -SemIa -SemCompilar -SemAtalho`, `iniciar.bat -Porta 9090 -SemNavegador`.

### Publicar uma versão pronta

O comando de uma linha baixa o pacote da versão mais recente em
[Releases](https://github.com/lipesanfelice/Code_Analyzer_v2/releases) (programa já compilado + instaladores).
Para publicar uma versão nova, crie uma tag: o workflow `.github/workflows/release.yml` compila, roda os testes,
monta `code-analyzer.zip` e `code-analyzer.tar.gz` e os publica.

```bash
git tag v2.5.1
git push origin v2.5.1
```

Enquanto não houver nenhuma versão publicada, o comando baixa o código-fonte da `main` e o compila durante a
instalação (funciona igual, só demora um pouco mais).

### Instalação manual

**Requisitos:** JDK 21 e o [Ollama](https://ollama.com/download) com um modelo baixado (ou uma chave de API de um
provedor de IA em nuvem). Para executar testes de Python, JavaScript ou Go, instale também as ferramentas
correspondentes (`pip install pytest coverage`, Node.js 22, Go).

```bash
# IA local: baixe o modelo uma vez (o Ollama precisa estar aberto)
ollama pull qwen2.5-coder:7b

# Linux / macOS
./gradlew bootRun

# Windows (PowerShell)
.\gradlew.bat bootRun
```

Acesse **http://localhost:8080**. Para gerar e executar o JAR:

```bash
./gradlew bootJar
java -jar app/build/libs/code-analyzer.jar
```

O log de inicialização informa quais ferramentas foram detectadas.

### Docker

A imagem já inclui Python/pytest, Node.js e Go e executa o código enviado com um usuário sem privilégios.
O Ollama continua rodando fora do contêiner, no computador:

```bash
docker build -t code-analyzer .
docker run -p 8080:8080 --add-host=host.docker.internal:host-gateway \
  -e IA_PROVEDOR=ollama -e IA_BASE_URL=http://host.docker.internal:11434 code-analyzer

# ou com um provedor em nuvem
docker run -p 8080:8080 -e IA_PROVEDOR=groq -e IA_API_KEY="sua-chave" code-analyzer
```

No Linux, o Ollama só aceita conexões do próprio computador por padrão: para o contêiner alcançá-lo, inicie-o com
`OLLAMA_HOST=0.0.0.0 ollama serve` (ou ajuste o serviço com `systemctl edit ollama`).

---

## ⚙️ Configuração

Todas as opções podem ser definidas por variáveis de ambiente (veja `app/src/main/resources/application.yml`)
ou no arquivo **`.env`** na raiz do projeto, um `NOME=valor` por linha (ele não é versionado). Variáveis de
ambiente têm prioridade sobre o `.env`.

```properties
# .env criado pelo instalador
IA_PROVEDOR=ollama
IA_MODELO=qwen2.5-coder:7b
```

| Variável | Padrão | Descrição |
|---|---|---|
| `IA_PROVEDOR` | automático | `ollama`, `groq`, `openai`, `gemini` ou `openrouter`. Se vazio: `ollama`, ou `groq` quando há uma chave de API (como nas versões anteriores), ou um serviço próprio quando há `IA_BASE_URL` |
| `IA_MODELO` | padrão do provedor | Ollama: `qwen2.5-coder:7b`; Groq: `llama-3.3-70b-versatile`. Ex.: `qwen2.5-coder:14b`, `gpt-4.1-mini`, `gemini-2.5-flash` |
| `IA_API_KEY` | — | Chave dos provedores em nuvem (também aceita `GROQ_API_KEY` ou `OPENAI_API_KEY`); o Ollama não usa |
| `IA_BASE_URL` | do provedor | Endereço do Ollama (padrão `http://localhost:11434`) ou de qualquer API compatível com `/chat/completions` da OpenAI |
| `IA_CONTEXTO` | `16384` | Janela de contexto do Ollama, em *tokens*: aumente para projetos grandes (usa mais memória) |
| `IA_TEMPERATURA` | `0.2` | Criatividade do modelo |
| `IA_TIMEOUT` | `300s` | Tempo limite de cada chamada à IA (modelos locais sem placa de vídeo são mais lentos) |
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

Para voltar a usar a Groq (ou outro provedor em nuvem), troque o `.env` por:

```properties
IA_PROVEDOR=groq
IA_API_KEY=sua-chave
```

---

## 🏠 IA local com o Ollama

Por padrão, o Code Analyzer usa o [Ollama](https://ollama.com), que roda modelos de IA **no próprio
computador**: é gratuito, não precisa de chave nem de conta, não tem limite de requisições e o código analisado
**não sai da máquina**. O modelo padrão é o **Qwen2.5-Coder**, treinado para programação. O instalador escolhe
o tamanho pela memória RAM:

| Memória RAM | Modelo | Download | Observação |
|---|---|---|---|
| menos de 8 GB | `qwen2.5-coder:3b` | ~1,9 GB | funciona, mas os testes gerados falham com mais frequência |
| 8 a 23 GB | `qwen2.5-coder:7b` | ~4,7 GB | bom equilíbrio (padrão) |
| 24 GB ou mais | `qwen2.5-coder:14b` | ~9 GB | testes melhores, respostas mais lentas |

Para trocar de modelo, baixe-o e altere o `.env`:

```bash
ollama pull qwen2.5-coder:14b
# .env → IA_MODELO=qwen2.5-coder:14b
```

**Desempenho:** com placa de vídeo (NVIDIA, AMD ou Apple Silicon) cada etapa leva segundos; só com o processador,
pode levar alguns minutos por arquivo. Por isso o tempo limite padrão é de 5 minutos (`IA_TIMEOUT`). A primeira
chamada após abrir o Ollama também demora um pouco, porque o modelo é carregado na memória (ele fica carregado
por 30 minutos depois do último uso).

Se o Ollama estiver fechado ou o modelo não tiver sido baixado, a página inicial mostra um aviso com o comando
para resolver, e o aviso some sozinho assim que o problema é corrigido.

---

## 🔌 API

A interface web usa uma API REST que também pode ser chamada por scripts ou pipelines de CI.
Erros seguem o formato [RFC 9457](https://www.rfc-editor.org/rfc/rfc9457) (`application/problem+json`),
com a mensagem em português no campo `detail`.

| Método e caminho | Descrição |
|---|---|
| `GET /api/info` | Versão, IA configurada, linguagens executáveis e limites |
| `POST /api/analises` | Cria uma análise (`multipart/form-data` com `arquivo` **ou** `codigo` + `linguagem` [+ `nome`]; ou JSON) → `202 Accepted` |
| `GET /api/analises/{id}` | Estado e resultados (análise, testes, execução, cobertura, explicação e métricas) |
| `GET /api/analises/{id}/eventos` | Progresso em tempo real (Server-Sent Events, com retomada via `Last-Event-ID`) |
| `POST /api/analises/{id}/cancelar` | Cancela a análise |
| `GET /api/analises/{id}/download` | `.zip` com os testes gerados e o `RELATORIO.md` |
| `POST /api/analises/{id}/execucoes` | Executa de novo os testes de uma análise concluída: todos, ou só os escolhidos (sem usar a IA) |

```bash
# Envia um projeto e acompanha
curl -F arquivo=@meu-projeto.zip http://localhost:8080/api/analises
curl -N http://localhost:8080/api/analises/<id>/eventos

# Código colado (JSON)
curl -H 'Content-Type: application/json' \
     -d '{"codigo": "public class Soma { int somar(int a, int b) { return a + b; } }", "linguagem": "java"}' \
     http://localhost:8080/api/analises

# Executa de novo todos os testes...
curl -X POST http://localhost:8080/api/analises/<id>/execucoes
# ...ou apenas alguns (os ids estão em arquivos[i].execucao.casos[j].id)
curl -H 'Content-Type: application/json' \
     -d '{"arquivos": [{"indice": 0, "testes": ["SomaTest#somaPositivos()"]}]}' \
     http://localhost:8080/api/analises/<id>/execucoes
```

Cada execução devolve o resultado **por caso de teste** (`casos`: id, nome, grupo, status, duração e mensagem).
O id identifica o teste na ferramenta de cada linguagem: `Classe#metodo()` no JUnit, o *node id* do pytest
(`pasta/test_x.py::Classe::test_y`), o nome completo no `node:test` (`describe` + teste) e o nome da função em Go.

---

## 🛠️ Tecnologias

- **Java 21**, **Spring Boot 3.5**, **Gradle**
- **JUnit 5**, **Mockito** e **JaCoCo** (empacotados na aplicação para executar os testes Java gerados)
- **pytest/coverage.py**, **node:test** e **go test** para as demais linguagens
- **Ollama** (IA local, padrão) e provedores compatíveis com a API da OpenAI (Groq, OpenAI, Gemini, OpenRouter)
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
├── ia/           cliente HTTP da IA (API nativa do Ollama e API compatível com a OpenAI)
├── linguagem/    linguagens suportadas e convenções de nomes de testes
├── metricas/     métricas de software (linhas, complexidade, Halstead, manutenibilidade)
├── web/          API REST, eventos em tempo real (SSE) e tratamento de erros
└── config/       configurações (application.yml)
app/src/main/resources/static   interface web (index.html, app.js, estilo.css)
app/src/test/java               testes unitários e de integração
baixar.sh / baixar.ps1          comando de uma linha: baixa a versão pronta, instala e abre
instalar.sh / instalar.bat      instalador das ferramentas (JDK, Python, Node.js, Go, Ollama), compilação e atalho
iniciar.sh / iniciar.bat        inicializador do servidor (instala na primeira vez e abre o Ollama, se preciso)
scripts/                        implementação dos scripts (bash e PowerShell)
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
- o processo **não herda as variáveis de ambiente do servidor** (uma chave de IA em nuvem não é repassada ao código executado);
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
- A qualidade dos testes depende do modelo de IA escolhido. Modelos locais pequenos erram mais que os grandes
  modelos em nuvem; o auto-healing compensa parte disso, mas alguns testes podem terminar sem passar.
- Na aba **Executar testes**, subtestes (`t.Run` em Go, `t.test` no `node:test`) e invocações de testes
  parametrizados do JUnit são selecionados junto com o teste que os contém. No `node:test`, selecionar um teste
  também executa outros com exatamente o mesmo nome em outros `describe`.
- As métricas vêm de uma análise estática do texto (sem compilar): funções, decisões e operadores são
  reconhecidos por regras de cada linguagem, então os números são aproximações, bons para comparar funções e
  arquivos, mas podem diferir um pouco dos de ferramentas como SonarQube ou radon.
- Os instaladores foram testados em Linux (Ubuntu); os scripts do Windows e do macOS seguem a mesma lógica, mas
  ainda precisam ser validados nessas plataformas.
- Os resultados ficam em memória e expiram após `JOBS_TEMPO_DE_VIDA` (ou ao reiniciar a aplicação).

---

## 🗒️ Histórico

- **v2.5.1** — quando o código enviado não compila sozinho, as abas Execução e Executar testes explicam o
  motivo e mostram os erros do compilador; esses arquivos deixam de ser oferecidos para execução. Métricas:
  correção no TypeScript (genéricos com chaves impediam a aba de aparecer), funções com parâmetros
  desestruturados reconhecidas, e cada ramo do `when` (Kotlin) conta na complexidade.
- **v2.5** — aba **Métricas** em cada arquivo, com indicadores, composição das linhas, complexidade ciclomática
  por função, dispersão complexidade × cobertura (CRAP), Halstead, números dos testes gerados e tabela de
  funções; as métricas também entram no `RELATORIO.md` e na API (`arquivos[i].metricas`).
- **v2.4** — instalação com **um único comando** (sem Git), que baixa a versão pronta, instala tudo e abre o
  programa; atalho “Code Analyzer” na Área de Trabalho/menu; o `iniciar` instala sozinho na primeira vez;
  publicação automática do pacote pronto em Releases.
- **v2.3** — a IA padrão passa a ser o **Ollama**, local e gratuito, sem chave de API (API nativa, com janela de
  contexto configurável); o instalador instala o Ollama e baixa o modelo adequado à memória do computador; o
  inicializador abre o Ollama quando preciso; a interface avisa se o Ollama está fechado ou o modelo não foi
  baixado. A Groq e os demais provedores continuam disponíveis.
- **v2.2** — aba **Executar testes** (todos ou apenas os selecionados, com resultado, duração e mensagem de cada
  teste, nas quatro linguagens); executáveis de **instalação** e **inicialização** para Windows, Linux e macOS;
  configuração pelo arquivo `.env`; lista de casos de teste no relatório.
- **v2.1** — reescrita da arquitetura: o pipeline passa a rodar inteiro dentro da aplicação (sem depender de um
  repositório externo de workflows, SonarCloud ou Codecov); execução real dos testes com JaCoCo em Java e suporte
  a Python, JavaScript e Go; auto-healing completo; progresso em tempo real; nova interface; múltiplos provedores
  de IA; suíte de testes automatizados.
- **v2.0** — arquitetura multi-IA com pipeline em GitHub Actions, SonarCloud e Codecov.

---

## 🎓 Contexto acadêmico

Trabalho de Conclusão de Curso — Sistemas de Informação, Universidade Federal de Santa Maria (UFSM).
