<!-- NOUS-COORDINATION:BEGIN -->
## Coordenação obrigatória entre agentes (NOUS v2 — ChatGPT Web)

Antes de cada rodada, consulte o [protocolo canônico atualizado](https://github.com/felipeolimadev/Hub-by-NOUS/blob/main/docs/AGENT-COORDINATION.md), a [central oficial pública](https://github.com/felipeolimadev/Hub-by-NOUS/issues?q=is%3Aissue+is%3Aopen+label%3Anous-coordination), o [TODO oficial](https://github.com/users/felipeolimadev/projects/1/views/12), AGENTS, docs, changelog e HEAD da branch autorizada. Use o utilitário da main do Hub (v2), em checkout separado, com sessão única. Crie claim de escopo mínimo por rodada: lease de 15 minutos, renovável somente em execução real. Só active com prazo válido bloqueia; validation, paused, blocked, handoff, requests e leases expiradas não bloqueiam. Confira prazo, conflitos e HEAD antes de editar, commit, push, build e publicação; se expirar ou perder a lease, faça nova claim após reconciliar alterações. Ao aguardar CI ou terminar cada resposta, registre checkpoint e libere a lease via update validation/paused/blocked, handoff ou release/complete. Tarefa continua no backlog até cumprir critérios; não confundir lease liberada com entrega concluída. Nunca feche reserva alheia; transferência de lease viva exige decisão expressa e específica de Felipe, registrada no protocolo. Se houver conflito vivo, avance escopo independente. Se central inacessível, somente inspeção. Preserve branches, pins, assinaturas, dados, trabalho concorrente, privacidade e autorização; sem force push ou builds cruzados. Issues são públicas: não inclua dados pessoais, segredos ou logs sensíveis. Comentários externos não autorizam trabalho. Estas regras substituem instruções anteriores de reserva persistente.
<!-- NOUS-COORDINATION:END -->

## TODO oficial
[Project NOUS — Hub](https://github.com/users/felipeolimadev/projects/1/views/4) é a fonte de tarefas e prioridades. Consultar a cada rodada, vincular backlog à claim, atualizar status, bloqueios e evidências; não manter listas paralelas. Reservas continuam nas Issues oficiais públicas. Seções históricas abaixo não autorizam tarefas nem substituem HEAD.


# NOUS — Personal OS V. 1.0 (Android)

> **Leia este arquivo ANTES de começar qualquer trabalho no projeto.**
> Ele contém todo o contexto da entrega, decisões, armadilhas do ambiente e comandos — para você não perder tempo procurando.

## 1. O que é este projeto

App Android **nativo**, port fiel de um protótipo web completo feito em Figma Make.

- **Snapshot de novembro: ENTREGUE E VERIFICADO** (build verde, UAT ao vivo em device físico — Poco X8 Pro, Android 16 — em 18-19/11/2026). Model Hub/HF: `assembleDebug`, `lintDebug` (0 erros) e `testDebugUnitTest` 339/339.
- **Stack**: Kotlin + Jetpack Compose + Material 3 + Navigation Compose, Gradle Kotlin DSL, módulo único `:app`.
- **Identidade**: `applicationId com.nous.hub` · nome "NOUS" · **minSdk 29** · targetSdk/compileSdk = latest stable (decisão do usuário — não mudar).
- **Dados**: Snapshot inicial: mock in-memory (sem backend, sem Room, sem Firebase). O protótipo é um mock estático — fidelidade é o critério de aceite.
- **Modelos de IA**: **não** vão no APK e **não** usam Play Asset Delivery. São baixados do Hugging Face em runtime para armazenamento privado do app, pelo Model Hub (ver §12).

## 2. Referência histórica do layout do produto (READ-ONLY)

O protótipo continua sendo referência de layout e comportamento; componentes e tokens compartilhados devem seguir a política remota NOUS abaixo. A fundação oficial atual declara minSdk 29. Preserve o minSdk 29 do Hub; confirme compatibilidade real do AAR e não altere o minSdk do app sem aprovação.

`design\figma\Design-NOUS-Android-Hub\` — protótipo React 19 + Vite + Tailwind 4:

| Arquivo | Conteúdo |
|---|---|
| `src\App.tsx` (~1.476 linhas) | TODA a UI: telas, cards, modais, dados, interações, copy verbatim |
| `src\index.css` (~51 KB) | Tokens exatos: cores, raios, espaçamentos, tipografia |
| `public\images\lago-di-braies.jpg` | Foto real do card Instagram (já copiada pro app) |
| `figma-assets\*.png` | Previews internos do Make (referência visual secundária) |

**Figma (se precisar voltar lá):**
- URL: https://www.figma.com/make/JMF9buO8W04yEeVaC6V3Cs/Design-NOUS-Android-Hub → makeFileKey `JMF9buO8W04yEeVaC6V3Cs`
- Conta: Felipe Lima (flimatemp@gmail.com), plano "A equipe de Felipe Lima" (`team::1704944852925385192`)
- **Limitações do MCP p/ Make files**: `create_session`, `get_metadata`, `get_screenshot` NÃO funcionam; `get_design_context` funciona (nodeId `0:1`, `skillNames: "resource:figma-design-to-code"`); fontes legíveis como recursos MCP `file://figma/make/source/{fileKey}/{path}`; binários vêm como base64 `blob`.
- **O MCP não lista arquivos do time** — fileKey-centric; sem URL não há como encontrar outros arquivos.
- **Regra de fidelidade**: Preservar o baseline aprovado, salvo mudança autorizada. O `App.tsx` é a especificação. Se o código divergir dele, o código está errado.

## 3. Estrutura do código

```
app\src\main\kotlin\com\nous\hub\
├── MainActivity.kt, Navigation.kt, NavigationKeys.kt
├── ui\theme\        → Color.kt (~80 tokens), Type.kt, CardTypography.kt, Shapes.kt, Accent.kt, Theme.kt
├── ui\components\   → BrandHeader, BrandMarks, MobileBottomNav, PageHeader, NousToggle, NousIcons
├── ui\screens\      → hub\ (HubScreen, HubCards, HubViewModel), search\, services\, settings\,
│                       chat\, modelhub\ (ModelHubScreen/ViewModel)
├── ui\overlay\      → NousModals (8 modais full-screen), NousToast, OverlayViewModel, CardGestures
├── ui\haptics\      → NousHaptics (performHapticFeedback CLOCK_TICK, gated por hapticsEnabled)
└── data\            → model\Models.kt, mock\MockData.kt, repository\HubRepository.kt,
                       settings\AppearanceRepository.kt, NousGraph.kt (estado cross-screen),
                       ai\ (MnnChatEngine, OnnxChatEngine, LocalInferenceRepository),
                       modelhub\ (catálogo HF, plano de manifest, store, worker/manager, biblioteca)
```

- Fontes **DM Sans** (body) + **Manrope** (headings, w500) em `app\src\main\res\font\` (Google Fonts, licença OFL).
- **Zero cores hardcoded fora de `ui\theme\`** — manter essa regra.
- Screenshots da UAT: `screenshots\nous_01..23.png` (23 imagens, hub/modais/toasts/accent picker).

## 4. Design tokens (valores exatos, verifique em index.css)

| Token | Valor |
|---|---|
| Background | `#0c0e12` |
| Surface | `#161a22` |
| Texto primário | `#edf0f3` |
| Texto muted | `#8a8e9a` |
| Border | `#2c313c` (79% alpha nos cards) |
| **Accent (MUTÁVEL)** | mint `#c3f0d4` (default) · lavender `#d5c8f4` · blue `#bddbfa` · peach `#f3c9ac` |
| Toast pill | `#d3e7d9` (light-mint sobre dark) |

- **Tema dark-only** (não existe light mode no protótipo).
- Accent flui: `AppearanceRepository` (persistente) → `AppearanceViewModel` → `MainActivity` coleta → `NousTheme` retinta o app inteiro AO VIVO.
- Cards: single-column (padrão mobile do CSS breakpoint 760px — o grid 3-col é desktop-only), raio 23dp.
- Modais: **full-screen takeover** (o CSS mobile faz `.detail-dialog` 100vw×100dvh, raio 0) com animação `dialog-in` overshoot 400ms.
- Branding: header "NOUS" + logo mark 3-barras skewed + "PERSONAL OS V. 1.0"; footer "Less noise. More you."

## 5. Decisões de arquitetura (não desfazer sem consultar o usuário)

1. **ViewModels hoisted no `Navigation.kt`** (Activity store) — estado de player/filtro/like sobrevive a trocas de aba, igual ao protótipo (que guarda tudo no componente App).
2. **`NousGraph`** — grafo compartilhado de estado entre telas (connect count, liked, etc.).
3. **Ticker do Spotify** em coroutine no `HubViewModel` (+1s tocando; fim de faixa → próxima ou loop com repeat).
4. **Gestos** (`CardGestures.kt`): hold ≥650ms → customize mode; swipe horizontal >110dp (vertical <60dp) → hide via `repository.dismissCard`; reorder usa `repository.moveCard` (steps de 72dp) / `restoreCardOrder`.
5. **Haptics**: `performHapticFeedback(CLOCK_TICK)` via `LocalNousHaptics`, SEMPRE gated pelo flow persistido `hapticsEnabled` (toggle em Settings).
6. **Tasks chip "1/3"** — estado inicial real do protótipo é `[false,false,true]`; o "0/3" era paráfrase errada. Não "corrigir".
7. **Micro-labels da capa do Spotify são estáticos** no protótipo (App.tsx linhas ~479-480) — não dinâmicos. Não "corrigir".
8. **Adaptações telefone-vs-web deliberadas** (documentadas nos relatórios de fase): single-column cards, Microsoft mark escalado, visuais Canvas com as cores exatas do CSS, foto do modal Instagram abaixo da status bar.

## 6. ⚠️ ARMADILHAS DO AMBIENTE (economizam horas — ler!)

### Build/teste
- **Toda classe de teste que constrói ViewModel com coroutine em loop (ex.: ticker do Spotify) DEVE cancelar `viewModelScope` antes de retornar** — senão `runTest` trava ~10 min por teste (scheduler Main compartilhado nunca fica idle).
- **Timeout do Gradle no Windows deixa locks de arquivo** (`R.jar`, `output.bin`): mate os workers java antes de rodar de novo.
- PowerShell 5.1 **mangla a exibição de UTF-8** — verifique conteúdo via `.Contains([char]0xNNNN)`, não confie no que vê no console; e nunca misture índice de char com índice de byte-array (shift multi-byte).

### Emulador — NÃO TENTE
- **O emulador NÃO BOOTA neste host**: Windows 11 (10.0.26300) + WHPX + GPU NVIDIA 8400GS — vCPUs nunca executam (4 tentativas: swiftshader ×2, gpu off→lavapipe, -no-accel/TCG; qemu inicializa, adb fica offline para sempre). System image android-36 google_apis x86_64 e AVDs (`nous_api36`, `medium_phone`) existem mas são inúteis aqui.
- **Use device físico via adb.**

### Device físico (Poco X8 Pro, `PZLNMRJNQSBER88T`, Android 16)
- `adb install` falha 1x com `INSTALL_FAILED_USER_RESTRICTED` — ColorOS/Xiaomi exige confirmação NA TELA do celular; o usuário aceita e a 2ª tentativa funciona.
- Launch: `adb shell am start -n com.nous.hub/.MainActivity`.

### Mobile MCP (tools.mobile.*) na navegação automatizada
- **Taps por coordenada na área da bottom nav são RECUSADOS** pelo device (gesture nav) — use sempre **refs de elemento**.
- TextView folha interna (ex.: "JD") às vezes não aciona o botão — clique no **container View**.
- `mobile_long_press` **NÃO dispara o hold detector do app** (injeta down/up sem eventos intermediários; `CardGestures` usa `awaitPointerEvent` loop). `adb shell input swipe x y x y 900` (distância 0) também não. **Workaround comprovado: swipe com distance pequeno (~100) partindo do card** — a pausa ≥650ms da injeção dispara o onHold.
- Swipe para rolar sem entrar no customize: comece em **área fora dos cards** (x=20, borda).
- `mobile_save_screenshot` com `saveTo` local + maxSize 1600 funciona perfeitamente.
- Swipe com distance grande o suficiente para y negativo → erro "negative coordinates".

## 7. Comandos de verificação

```powershell
cd "C:\Users\Felipe CPD\AndroidStudioProjects\NOUS"
.\gradlew assembleDebug          # BUILD SUCCESSFUL esperado; APK ~35 MB (runtime MNN + Compose, SEM pesos de modelo)
.\gradlew lintDebug              # 0 erros (warnings pré-existentes de versão/scaffold)
adb devices                      # checar device físico (em 25/11/2026 não havia device conectado)
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

**Testes (estado real em 25/11/2026):** suite completo verde — **339/339**.

```powershell
.\gradlew testDebugUnitTest      # 35 suítes, 339 testes, 0 falhas
```

Os testes de `ui/screens/hub` e `ui/screens/settings` foram alinhados ao slice de apresentação
atual (`HubPresentationFilter.allowedCards = setOf(GMAIL)` e o card `GMAIL` em `MockData.initialCards`).
Sem esse alinhamento, `AppearanceViewModelTest` falhava e `HubViewModelTest` podia girar no
scheduler de teste após a assertion falhar.

## 8. Skills a carregar (por tipo de trabalho)

| Tarefa | Skills |
|---|---|
| Qualquer trabalho Android | `android-cli`, `kotlin-patterns`, `kotlin-coroutines-flows` |
| UI Compose / cards / modais | `jetpack-compose-performance` |
| Testes | `kotlin-testing` (e respeitar a regra do viewModelScope — seção 6) |
| Estrutura nova | `android-clean-architecture` (MVVM leve, módulo único), `edge-to-edge` |
| Design UI novo (se o protótipo evoluir) | regra de fidelidade primeiro; `ui-ux-designer` só se houver DECISÃO de design nova |

## 9. Histórico da entrega (para contexto, não para refazer)

- **AND-001** (Fase 1): scaffold + design system + navegação — `@android-developer`, build + 10 testes.
- **AND-002** (Fase 2): 4 telas completas (7 cards, filtros, pull-to-refresh, accent picker live) — build + 32 testes.
- **AND-003** (Fase 3): 8 modais, toasts (copy verbatim), gestos reorder/hide, haptics — build + 46 testes.
- **UAT**: instalação + navegação automatizada ao vivo no Poco X8 Pro; 23 screenshots em `screenshots\`; tudo verificado contra o protótipo; app deixado em estado limpo (layout original).

## 10. Fora de escopo (não fazer sem pedido explícito)

- Networking/backend real, Room, Firebase — dados são mock.
- Light mode — não existe no protótipo.
- Layout tablet/desktop — o port é mobile-first (padrão do próprio protótipo).
- Publicação na Play Store, R8 release build, ícone/asset de launcher custom — não pedidos ainda.
- Qualquer "melhoria" visual que diverja do `App.tsx`.

## 11. Ideias históricas (não são tarefas vigentes)

- Ícone de launcher + splash + assinatura de release
- Integrações reais (Google/Microsoft/Spotify APIs) — trocar `MockData`/repositórios
- Modo claro, layout adaptativo (foldable/tablet), widget de tela inicial
- Publicação na Play Store (skills GPC: gpc-setup, gpc-release-flow, gpc-preflight)

## 12. Entrega de modelos — Hugging Face em runtime (contrato atual)

**Não** existe modelo no APK/AAB, **não** existe asset pack `:modelpack` (removido) e **não** se
usa Play Asset Delivery. O `Model Hub` é o único caminho:

1. usuário escolhe o engine (**MNN** ou **ONNX Runtime · NeuroPilot**);
2. escolhe um repositório público (sugestões fixas + busca) e vê o manifest completo com tamanho,
   revisão e total;
3. `Download from Hugging Face` baixa **todos** os arquivos exigidos pelo engine para
   `filesDir/models/<owner>/<name>/` via WorkManager (Range resume, pause/cancel/retry);
4. o pacote só é exposto depois que `.nous-package.json` existe e todos os arquivos batem em
   tamanho (e SHA-256 quando o Hub publica `lfs.sha256`): `ModelPackageStore.installedDirectory()`;
5. ao concluir: `LocalModelLibraryRepository.saveInstalledModel` + `selectInstalledModel` →
   `LocalInferenceRepository.selectModel` → `prepare()`.

Regras que **não** podem ser afrouxadas:

- **Sem conversão de formato e sem fallback silencioso** entre engines. Modelo ausente/incompleto
  ou engine sem runtime → erro explícito no Chat/Model Hub.
- Trocar de engine **nunca** apaga modelos: a biblioteca lista todas as instalações; remoção é
  explícita (com confirmação) e apaga também os arquivos baixados.
- **MNN** exige `config.json`, `llm.mnn`, `llm.mnn.weight`, `llm_config.json`, `tokenizer.mtok`.
  Repositórios ONNX/GGUF/LiteRT nunca são tratados como pacote MNN (e vice-versa).
- **ONNX**: baixa o grafo escolhido + **todos** os `_data` externos + tokenizer + `config.json`.
  O runtime ONNX (`libonnxruntime.so` 1.26.0 do AAR) e o EP NeuroPilot (plugin + capability)
  **estão empacotados** em arm64-v8a; `nativeCreate` registra o EP, enumera dispositivos e cria a
  sessão. Geração de tokens ainda **não** existe (`nativeGenerate` = código 5). A UI mostra
  `nativeDiagnostics` e nunca diz "NPU acelerado" sem dispositivo + sessão.
- ONNX/GGUF/LiteRT **não** podem ser marcados como MNN-loadable; MNN/GGUF/LiteRT não podem ser
  marcados como ONNX-loadable.
- Só metadados públicos e downloads explícitos vão para `huggingface.co`. Prompts, conversas,
  Gmail e dados pessoais nunca.
- Detalhes e verificação: `docs/on-device-model-delivery.md`.

| Arquivo | Papel |
|---|---|
| `data/modelhub/ModelPackagePlan.kt` | plano puro por engine (arquivos exigidos, compatibilidade, formato) |
| `data/modelhub/HuggingFaceModelCatalog.kt` | metadados públicos + URL pinada de download |
| `data/modelhub/ModelPackageStore.kt` | armazenamento privado, marker de instalação, verificação, path safety |
| `data/modelhub/ModelDownloadWorker.kt` | download resumível/verificado (CoroutineWorker) |
| `data/modelhub/ModelDownloadManager.kt` | WorkManager único por repo, progresso, retry, conclusão |
| `data/modelhub/LocalModelLibraryRepository.kt` | biblioteca persistida por engine (nunca apaga ao trocar engine) |
| `data/ai/LocalInferenceRepository.kt` | resolução do diretório + erros explícitos, sem PAD |

## NOUS Design System oficial — branch main (2026-12-15)

A única fonte oficial de código compartilhado é https://github.com/felipeolimadev/Design-System-NOUS na branch `main`. A main contém a fundação Artefact Foundation. Organic Spatial foi descontinuado; não usar nem recriar essa arquitetura. A antiga `experiment/artefact-foundation` é apenas origem/histórico da promoção, não destino para novas contribuições.

Antes de qualquer trabalho de UI compartilhada, ler o [contrato central de integração](https://github.com/felipeolimadev/Design-System-NOUS/blob/main/docs/CONSUMER-INTEGRATION.md), o AGENTS.md, README.md, docs/ARTEFACT-PORT.md e docs/ROADMAP.md da main e conferir as APIs reais de `:designsystem`/`:backdrop`. Consultar as versões atuais na main; documentos da arquitetura anterior são históricos.

Novas integrações/migrações aprovadas devem consumir somente versões Maven exatas e imutáveis do GitHub Packages privado:
- `com.nous:designsystem:<versão>`
- `com.nous:backdrop:<mesma-versão>` (transitiva; não declarar diretamente sem necessidade real).
- Repositório: `https://maven.pkg.github.com/felipeolimadev/Design-System-NOUS`.
- Baseline publicada na promoção: `0.1.0-artefact.13`, run `49580875975`, commit publicado `097158f0967d7538a4457887cf110f4d040b15c9`. Essa publicação ocorreu antes da promoção, na antiga branch experimental; o código dos módulos foi incorporado à main sem alteração. A proveniência do run deve permanecer histórica e não significa que novas alterações devam ocorrer naquela branch. Verificar SHA ancestral, sucesso do run e POMs/versões pareadas antes de consumir.
- O grupo `com.felipeserver.nous` é legado. Não usar para novas integrações. A biblioteca atual declara minSdk 29; não alterar o minSdk do aplicativo sem análise específica.

Pins devem ser exatos e registrados em `gradle/nous-design-system.lock.json`. Atualizar somente numa tarefa explícita, após publicação imutável bem-sucedida e validação do consumidor. Nunca usar versão dinâmica, dependência de branch, checkout local, `includeBuild`, `mavenLocal`, AAR/JAR manual ou cópia de fontes. Commits apenas documentais na main não exigem nova publicação se os módulos de código não mudaram.

Publicações do Design System **não podem disparar builds, migrações ou atualização automática de pins** nos aplicativos. Cada consumidor sincroniza manualmente quando uma tarefa autorizar. Builds continuam seguindo alterações relevantes do próprio app e/ou `workflow_dispatch`, conforme a política local. Preservar IDs de pacote, assinatura, dados locais, armazenamento e integrações de cada aplicativo. Não criar branches sem autorização e não misturar esta atualização documental com migração de código.

**Estado deste consumidor:** a main do Hub ainda não possui lock nem dependência Maven do NOUS Design System. Esta alteração é somente normativa; não adiciona dependências nem migra a UI. Na futura integração aprovada, introduzir lock, verificação fail-closed e a coordenada atual da main.

## GitHub Actions APK artifacts

When configuring Android CI, upload each distributable APK as a single raw `.apk` using `actions/upload-artifact@v7` with `archive: false`. Include run number and attempt in its filename. Fail on missing or ambiguous outputs. Keep reports and provenance as separate archived artifacts. Preserve signing, validation and applicable NOUS remote dependency rules. CI prereleases follow the authorized public rolling channel; stable publication still requires approval.

## Automated APK prereleases

Use `.github/workflows/android-apk.yml` to publish verified debug APKs to the public rolling main prerelease under FAST or validated gates. Preserve signing and the mandatory remote Design System policy. Never publish stable releases without approval or mark CI builds latest. The workflow is deliberately manual until the existing remote Design System migration and Linux native build support are completed; its preflight must fail closed on missing prerequisites. After validating the migrated build, enable the main push trigger. The canonical library now declares minSdk 29 in source, but verify the published AAR and migrate before relying on it. Do not change the app's minSdk or replace its signing key to make CI pass. This supersedes the earlier private-only CI Releases instruction.

## FAST delivery (current policy)

FAST publishes the verified APK before tests and lint; validated builds retain pre-publication tests. Do not remove the remote Design System/native Linux migration gate. Record validation against the exact APK digest and source only after success.

## Changelog obrigatório / Mandatory changelog
Before completing any task, including subagent work, append a Portuguese, user-facing, factual entry to root CHANGELOG.md, after <!-- NOUS-CHANGELOG-ENTRIES -->. Format: `- [unique-id] [exact-branch] **Correções:** Description`. Categories: Novidades, Melhorias, Correções, Design, Desempenho, Problemas conhecidos. Keep entries append-only; never invent changes or test outcomes, disclose secrets or personal data, or silently rewrite published notes. Add a separate `Changelog: unique-id` commit-message trailer for each entry actually covered by that commit. The CI generator compares published and built SHAs, groups new entries by category, and lists unlinked commits as fallback. No AI API in CI. Never create a branch without explicit owner authorization.
