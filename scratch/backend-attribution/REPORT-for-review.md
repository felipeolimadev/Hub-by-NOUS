# NOUS — Otimização GPU (MNN/OpenCL): relatório técnico para revisão independente

**Data:** 25/11/2026
**Device:** Poco X8 Pro (MediaTek, GPU classe Mali), Android 16, `adb PZLNMRJNQSBER88T`
**App:** `com.nous.hub` 1.0, APK debug 48.672.400 B
**Repo:** `C:\Users\Felipe CPD\AndroidStudioProjects\NOUS` (não é repositório git — não há diff histórico)
**Modelo:** LFM3 1.7B 4-bit MNN (1.307 GB), asset pack `nous_lfm3_17b`
**Runtime:** MNN 3.6.2, commit `7e3c6fb5225d3ccf22807ee641332669df34650d`, build OpenCL em
`C:\Users\Felipe CPD\AppData\Local\Temp\NOUS-MNN-3.6.2\project\android\build_64_nous_opencl`

---

## 1. Resumo executivo

| Item | Estado |
|---|---|
| Seleção de backend CPU/GPU/NPU + benchmark na UI | completo (herdado de sessão anterior) |
| Instrumentação de atribuição por operação | completo (herdado), artefato JSON |
| Warm-up OpenCL no `load()` | **implementado, verificação incompleta** |
| `chunk` / `chunk_limits` (decisão aprovada) | **decidido e delegado, NÃO implementado** |
| Correção multi-turno pós-warm-up | parcial (2 turnos + prompt longo) |
| TTFT | quebrado (`0 ms` sempre) |
| Documentação do ciclo | inexistente |

Conclusão honesta: existem **três variáveis não controladas** nas medições (presença do
`mnn_cachefile.bin`, estado térmico, ordem dos pares baseline/profiled). A melhora observada no
prefill longo (43 s → 19 s) é real, mas **não tem explicação causal comprovada** no código atual.

---

## 2. Ponto de partida (herdado de sessão anterior)

Pipeline existente:

- `scripts/build-mnn-android.ps1` (runtime CPU)
- `scripts/build-mnn-android-opencl.ps1` (runtime OpenCL; aplica `MNN-3.6.2-llm-gpu-time.patch` e
  `MNN-3.6.2-op-attribution.patch`)
- `app/src/main/cpp/mnn_chat_jni.cpp`
- `app/src/main/kotlin/com/nous/hub/data/ai/MnnChatEngine.kt`
- `app/src/main/kotlin/com/nous/hub/data/ai/LocalInferenceRepository.kt`
- `app/src/main/kotlin/com/nous/hub/data/ai/InferenceModels.kt`
- UI: `app/src/main/kotlin/com/nous/hub/ui/screens/chat/ChatScreen.kt`, `ChatViewModel.kt`

A sessão anterior terminou **após rodar** `MnnBackendAttributionInstrumentedTest` no device
(artefato `cache/backend-attribution/cpu-opencl-attribution.json`, 37.012 B, 11:17), sem análise escrita.

### Patch aplicado no MNN (git status do checkout temporário)

```
A source/core/NousOpProfile.hpp
M source/core/Pipeline.cpp                      (+88 linhas, instrumentação por op)
M transformers/llm/engine/include/llm/llm.hpp   (+3)
M transformers/llm/engine/src/llm.cpp           (+13, getRuntimeLastGpuTimeMs)
M transformers/llm/engine/demo/llm_demo.cpp     (1 linha)
```

Nada mais foi alterado no MNN. `LinearAttentionBufExecution.*` é upstream (chunked prefill nativo).

---

## 3. Baseline medido (antes de qualquer mudança)

`MnnBackendAttributionInstrumentedTest`, 64 tokens novos, pares baseline→profiled **sequenciais**:

| Caso | base prefill | base decode | base total | prof prefill | prof decode | prof total |
|---|---|---|---|---|---|---|
| cpu/short | 1.231 ms | 4.632 | 5.881 | 277 | 3.203 | 3.493 |
| cpu/synthetic_mail_32 | 32.032 | 5.295 | 37.446 | 29.017 | 4.309 | 33.453 |
| gpu/short | 1.432 | 6.118 | 7.589 | 318 | 4.467 | 4.798 |
| gpu/synthetic_mail_32 | **43.493** | 5.523 | 49.150 | 19.184 | 5.329 | 24.694 |

Rodada 2 (11:27) confirmou: gpu/long base 43.181 / prof 19.095; gpu/short base 1.615 / prof 335.

Perfil de ops (gpu/long, rodada 2):

- 18 entradas agregadas
- `LinearAttention` prefill = **18.398 ms em 13 dispatches** (96% do prefill medido)
- **0 fallback**; todas as entradas com `actual_backend=3` (OpenCL)
- soma de dispatch no decode = 660 ms para 5.278 ms medidos

---

## 4. Fatos extraídos do código do MNN (referência para auditoria)

1. `llmconfig.hpp:195-216` — `backend_type`, `thread_num`, `precision` (default `low`), `power`
   (default `normal`), `memory` (default `low`).
2. `llm.cpp:251-297` `initRuntime()` — só `"high"`/`"low"` são mapeados para `BackendConfig`;
   `opencl` faz `config.numThread |= 64; |= 512`.
3. `MNNForwardType.h:70-84` — `64 = MNN_GPU_MEMORY_BUFFER`, `512 = MNN_GPU_RECORD_BATCH`
   (**record queue exige extensão Qualcomm**); tuning: `NONE=1, HEAVY=2, WIDE=4, NORMAL=8, FAST=16`.
4. `OpenCLBackend.cpp:1740-1779` — tuning level vem desses bits; sem bit setado permanece `Wide`
   (default) e imprime aviso.
5. `llm.cpp:404-409` — `module_config.shapeMutable = false` para OpenCL → **shapes fixos**.
6. `llm.cpp:243-246` — `rtg->setCache(tmpPath + "/mnn_cachefile.bin")`.
7. `OpenCLRuntime.cpp:1271+` — `setCache` carrega **somente "Auto Tuning Info"**; programas
   compilados **não** são cacheados.
8. `llm.cpp:238` — `DYNAMIC_QUANT_OPTIONS` = `dynamic_option`; consumido **apenas** em
   `CPUIndexedLinear.cpp:518` (MoE). Irrelevante para LFM3 denso/OpenCL.
9. `llm.cpp:205-213` + `CPUAttention.cpp:157-162` — `attention_mode=8` = flash attention **de CPU**,
   `quantMode=0`.
10. `FusedProjBufExecution.cpp:194-200` — o caminho fundido de projeção exige `Memory_Low`;
    `ConvBufExecution.cpp:1030-1046` usa conv low-memory sob `MNN_LOW_MEMORY`.
11. `llm.cpp:762-854` — chunked prefill: `chunk` = `mBlockSize`; o resto é arredondado para o
    **menor valor de `chunk_limits` >= resto** (com `[256,128,1]`: shapes 256/128/1); padding ajusta
    `validLogitStart/Size`.
12. `llm.cpp:1078-1101` — prompt <= `mBlockSize` faz passe único com shape exato.
13. `llm.cpp:770` — assert `gen_seq_len <= 0 || seq_len <= mBlockSize` no decode.
14. `llm.cpp:582-592` `switchMode` — prefill desliga record queue (`0`), decode pede `512`
    (no-op sem Qualcomm).
15. `llm.cpp:970-971` — atenção linear "folds every past token and cannot drop a span" → edição de
    histórico exige replay.
16. `OpenCLRuntime.cpp:101/245` + `:290` — `MNN_GPU_TIME_PROFILE` liga `CL_QUEUE_PROFILING_ENABLE`
    e **exclui** o caminho de recordable queue (`#if !defined(ENABLE_OPENCL_TIME_PROFILER)`).
17. `LinearAttentionBufExecution.hpp:91` — `mChunkSize = 16` fixo; prefill de ~2.575 tokens
    ~= 161 chunks x 3 kernels x 13 camadas.

### Config efetiva da sessão

`modelpack/src/main/assets/model/config.json`:

```json
{
  "backend_type": "cpu",
  "thread_num": 4,
  "precision": "low",
  "memory": "low",
  "dynamic_option": 2,
  "sampler_type": "mixed",
  "temperature": 0.8, "top_k": 40, "top_p": 0.9, "min_p": 0.05
}
```

Override do app (`mnn_chat_jni.cpp:300-309`):

```
prompt_cache=false, precision=normal, use_template=false, reuse_kv=false,
backend_type=<selecionado>, use_mmap=true, tmp_path=<cache>
```

**Não há `chunk`, nem `power`, nem `use_cached_mmap`.**

---

## 5. Implementação atual do warm-up (`MnnChatEngine.kt`)

- `warmUpEnabled = backend != CPU` (default de construtor, linha 60).
- Chamado em `load()` após `nativeHandle = handle` e **antes** de `_readiness = Ready` (linha 158),
  dentro de `lifecycleMutex`.
- `runWarmUpIfNeeded` (linhas 181-245):
  - prompt renderizado por `Lfm3ChatTemplate` quando LFM3
  - `isolated = true`, `maxNewTokensOverride = 2`
  - `withTimeoutOrNull(45_000)`; cancelamento pedido ao nativo + `join` com 5 s de graça
  - `generationMutex`; aborta se `closing` ou handle mudou
  - loga `MNN_WARMUP` com `promptChars/promptTokens/elapsedMs/outcome`
- `WARM_UP_PROMPT` = 1.352 chars (medido: **328 tokens**, já com template).
- Não escreve `chatHistory`/`lfm3History`, não emite eventos, não define `pendingGenerationStats`.
- `release()` foi reordenado para `lifecycleMutex -> generationMutex` (linhas 393-415), alinhado a
  `load()`.

---

## 6. Campanha de medição completa

| Run (hora) | Warm-up | gpu/short base prefill | gpu/long base prefill | gpu/long prof prefill |
|---|---|---|---|---|
| run1 (11:23) | — | 1.432 | 43.493 | 19.184 |
| run2 (11:27) | — | 1.615 | 43.181 | 19.095 |
| after-warmup (12:03) | 2.273 chars / 18.006 ms | 664 | 41.502 | 19.091 |
| after-long-warmup (12:25) | 8.858 chars / 80.248 ms | 774 | 39.755 | 19.048 |
| after-chunk (12:47) | 1.352 chars / 14.758 ms | 2.732 | **59.906** | 41.820 |
| after-final (12:51) | 1.352 chars / 5.145 ms | 577 | **19.108** | 18.740 |

Referência CPU (estável): long base prefill 28.6-32.0 s, prof 28.8-30.6 s.

Duração dos testes instrumentados: 162 s (baseline), 238 s (warm-up longo), 221 s ("chunk").

---

## 7. Evidência de correção

`MnnWarmUpChatInstrumentedTest` (2 turnos de Chat + 1 prompt longo isolado, GPU selecionada):
**PASS** em 12:32.

```
MNN_WARMUP: backend=gpu promptChars=2273 elapsedMs=24275 outcome=ok
MNN_WARMUP_CHAT: ok=true chatChars=126 promptTokens=26 generatedTokens=34 stop=model stop token
```

Ressalva: essa execução usou a versão anterior do teste (1 turno); a versão atual (2 turnos +
`TOPIC_WORDS`) ainda não tem resultado capturado — `instrument-cold.txt` estava vazio às 13:03.

---

## 8. Inconsistências e riscos (foco da revisão)

**I1 — `chunk` não existe no código.** `Select-String` por `chunk` em `mnn_chat_jni.cpp` = 0
ocorrências; `runtimeConfig` (linhas 300-309) é idêntico ao original; arquivo com 25.144 B (mesmo
tamanho de 10:57). A rodada rotulada "chunked" (12:47) **não** aplicou `chunk`. Qualquer conclusão
que atribua o ganho a `chunk` é inválida.

**I2 — Mesma configuração, resultados 3x diferentes.** `after-chunk` (59.906 ms) e `after-final`
(19.108 ms) rodaram o mesmo binário, mesmo warm-up de 1.352 chars, minutos de diferença.

**I3 — Warm-up do mesmo prompt: 14.758 ms vs 5.145 ms.** E 24.275 ms com 2.273 chars. Variância não
explicada; o único guard é o timeout de 45 s.

**I4 — `mnn_cachefile.bin` desapareceu.** Em 12:24 existia (154.788 B, mtime 10:52). Às 13:03 **não
existe**; o diretório `lfm3-1.7b-precision-normal-v1-gpu` tem mtime 12:53, coincidindo com o início
da rodada "cold". Ou seja: parte das medições rodou **com** cache de tuning e parte **sem**, sem
registro de qual era o caso. Este é o suspeito principal de I2/I3.

**I5 — `after-warmup` contradiz `after-final`.** Warm-up de 2.273 chars deixou o prefill longo em
41,5 s; warm-up **menor** (1.352 chars) deixou em 19,1 s. Se o mecanismo fosse compilação de kernels
por shape, o oposto seria esperado. Hipótese alternativa: `after-final` herdou o tuning cache escrito
pela rodada anterior — não verificado.

**I6 — TTFT sempre 0.** `last_ttfa_us` vem 0 do MNN em 100% das amostras; a UI
(`ChatScreen.kt:467-477`) renderiza "0 ms" em vez de "indisponível".

**I7 — `actualBackend` nulo para GPU por construção.** `mnn_chat_jni.cpp:566` devolve `0` só quando
`requested_backend == 0`, senão `-1`. O perfil de ops prova 100% OpenCL, mas
`stats.placementVerified` fica `false` e a UI diz "runtime did not report the effective backend"
mesmo com prova disponível em modo benchmark.

**I8 — Comparação baseline x profiled confundida.** O "baseline" é sempre o primeiro uso daquele
shape no processo; o "profiled" é o segundo. A diferença mede aquecimento, não a instrumentação.

**I9 — Verificação incompleta.** Não há resultado registrado de `testDebugUnitTest` após as mudanças,
nem execução de `GmailMnnParserInstrumentedTest` (regressão do caminho isolado), nem do caso
"resto módulo 256 < 128" que o contrato atualizado exigia.

**I10 — Riscos de concorrência/latência.** O warm-up roda dentro de `lifecycleMutex` (via `load()`)
e segura `generationMutex` por até 45 s. `LocalInferenceRepository.prepareLocked` segura
`engineMutex` nesse intervalo, então `selectBackend`/`prepare` concorrentes ficam bloqueados até o
fim do warm-up. `close()` é fire-and-forget, mas `release()` espera.

**I11 — Efeito colateral de stats.** `runWarmUpIfNeeded` chama `nativeGetLastStats`
(linhas 236-238) para logar `promptTokens`; isso lê e sobrescreve contadores nativos da sessão antes
do primeiro turno real. Inofensivo hoje (são relidos ao fim de cada geração), mas é acoplamento
implícito.

**I12 — Nenhum documento atualizado.** `docs/on-device-model-delivery.md` não menciona backends,
warm-up, `chunk` nem o custo de primeira execução.

---

## 9. Fora de escopo (não implementado)

`chunk`/`chunk_limits`, `power: high`, `use_cached_mmap`, build A/B sem `MNN_GPU_TIME_PROFILE`,
patch de `CHUNK_SIZE` no MNN, reuso de KV entre turnos (`reuse_kv`/`prompt_cache`), correção do TTFT,
qualquer mudança de UI, qualquer mudança no modelpack.

---

## 10. Artefatos e reprodução

```
scratch/backend-attribution/
  run1.json run2.json                       baseline
  before-warmup.json after-warmup.json after-warmup-run2.json
  after-long-warmup.json after-chunk.json after-final.json
  warmup-live.txt warmup-long.txt chunk-warmup.txt final-warmup.txt
  instrument-*.txt chat-check.txt
  REPORT-for-review.md
```

Build:

```powershell
.\gradlew assembleDebug -PmnnSourceRoot="C:\Users\Felipe CPD\AppData\Local\Temp\NOUS-MNN-3.6.2" `
  -PmnnInstallRoot="C:\Users\Felipe CPD\AppData\Local\Temp\NOUS-MNN-3.6.2\project\android\build_64_nous_opencl" `
  -PmnnOpenClPackaged=true -PandroidSdkRoot="C:\Users\Felipe CPD\AppData\Local\Android\Sdk"
```

Medição:

```powershell
adb shell am instrument -w -r -e class com.nous.hub.MnnBackendAttributionInstrumentedTest com.nous.hub.test/androidx.test.runner.AndroidJUnitRunner
cmd /c "adb exec-out run-as com.nous.hub cat cache/backend-attribution/cpu-opencl-attribution.json > out.json"
```

---

## 11. Perguntas objetivas para o revisor

1. A hipótese "custo de primeira prefill = compilação de kernels por shape" sobrevive a
   `after-warmup` (41,5 s com warm-up de 2.273 chars) versus `after-final` (19,1 s com 1.352 chars)?
2. `mnn_cachefile.bin` (tuning only) pode explicar 40 s de diferença? Se sim, o mecanismo correto é
   "aquecer shapes" ou "persistir tuning"?
3. O warm-up deve existir, ou o caminho correto é `chunk` + cache de tuning controlado?
4. `chunk=256` com `chunk_limits=[256,128,1]` é seguro para LFM3 híbrido (`sliding_window=256`,
   máscara float) — e o padding do resto pode alterar logits?
5. Segurar `generationMutex` por 45 s dentro de `load()` é aceitável, ou o warm-up deveria ser
   assíncrono e best-effort após `Ready`?
6. `actualBackend` deve passar a reportar GPU quando o perfil de ops prova 100% OpenCL, ou a
   política de "nunca assumir acelerador" está correta?

---

## 12. Adendo (13:03-13:10) — correção da conclusão

Artefatos novos produzidos depois da primeira versão deste relatório:

| Artefato | Condição | Situação |
|---|---|---|
| `after-coldcache.json` (13:03) | `mnn_cachefile.bin` apagado | **inválido**: 36.931 B idênticos a `after-final.json`; o processo crashou, o arquivo é cópia estale |
| `after-freshns.json` (13:07) | namespace GPU novo, controlado | **autoritativo** para o pós-mudança |
| `multiturn.txt` (13:10) | 2 turnos de Chat + prompt de 320 tokens | PASS |

### 12.1 O ganho de 19,1 s era artefato de cache

`after-freshns` (namespace novo):

| Caso | base prefill | prof prefill |
|---|---|---|
| gpu/short | 650 ms | 287 ms |
| gpu/synthetic_mail_32 | **41.318 ms** | 19.011 ms |

Portanto: com o warm-up de 328 tokens, o prefill longo cold continua em **41,3 s**, contra 43,2 s
sem warm-up (run2). O valor de 19,1 s em `after-final` era herança de um `mnn_cachefile.bin`
preexistente. Conclusão revisada: **o warm-up NÃO resolve o cold do prefill longo**; ele melhora
apenas decode e prompts curtos (prefill 650 vs 1.615 ms base).

Isso confirma I1/I4/I5 e explica I2: a variável que produzia 3x de diferença era a presença do
arquivo de tuning cache, não o código.

### 12.2 Variância do warm-up (mesmo prompt de 1.352 chars / 328 tokens)

| Medição | elapsedMs |
|---|---|
| 12:03 (prompt 2.273 chars) | 18.006 |
| 12:24 (prompt 8.858 chars) | 80.248 |
| 12:32 (prompt 2.273 chars) | 24.275 |
| 12:44 | 14.758 |
| 12:50 | 5.145 |
| 13:05 | 11.694 |
| 13:10 | 9.931 |

Faixa de 5,1 s a 24,3 s para o mesmo insumo. Não há relação estabelecida com ordem, cache ou
temperatura — nenhuma dessas variáveis foi registrada nas rodadas. Qualquer decisão de produto com
base nesse número é prematura.

### 12.3 Correção funcional multi-turno (agora com a versão de 2 turnos)

```
MNN_WARMUP: backend=gpu promptChars=1352 promptTokens=328 elapsedMs=9931 outcome=ok
MNN_WARMUP_CHAT: ok=true turn1Chars=117 turn2Chars=188 turn2TopicHits=3 turn2Generated=45
                 longPromptTokens=320 longAnswerChars=119
```

Dois turnos consecutivos completaram, o segundo manteve o tópico, e o prompt longo isolado
respondeu. A ressalva anterior (§7) está resolvida: a versão de 2 turnos foi executada e passou.

### 12.4 Estado do device

A partir de ~13:10 o device `PZLNMRJNQSBER88T` saiu do adb (`adb devices` vazio; `kill-server` /
`start-server` não recuperou). Todo trabalho de medição está **bloqueado** até reconexão física.

### 12.5 Consequência para o plano

1. Warm-up deixa de ser candidato a corrigir prefill longo — permanece apenas como melhora de
   decode/prompt curto, e ainda com custo de load não controlado.
2. `chunk` continua sendo a única alavanca plausível para o cold de prefill longo, e continua
   bloqueado até existir paridade de logits.
3. As medições anteriores a 13:05 não devem ser usadas para decisão; a tabela da §6 é histórica.
