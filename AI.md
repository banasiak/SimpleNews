# On-device AI for grouping headlines by story

Researched on 2026-12-19. **Decision: not now.** The owner judged Google's on-device embedding API
too unstable to build on yet. Nothing here is implemented. Read this before looking into the idea
again, so the search is not repeated.

## The idea

Pass every headline through an embedding model, cluster the vectors by similarity, then pass each
cluster to an LLM that writes a group title and a one or two sentence summary. It would work only on
devices with AICore, and the owner does not want to bundle a model in the APK.

## How this was researched

Web searches and the pages they led to, read by a helper agent. No code was written, no SDK was
added and nothing was run on a device. Every figure below comes from Google's documentation or a
third-party listing, not from a measurement of ours. Where the documentation was silent, this file
says so.

## What Google provides

### ML Kit Embedding API (`genai-embedding`)

This is the part the idea depends on, and the reason for the decision.

- **Stage:** preview. The page says it "is not subject to any SLA or deprecation policy". The
  artifact was `com.google.mlkit:genai-embedding:1.0.0-alpha2`. It needs minSdk 26 and Kotlin 2.0.
- **Developer Preview gate:** the page says the device's Google account must be in the AICore
  Developer Preview program, with the Developer Preview AICore APK and the latest Private Compute
  Services app. We did not read the Developer Preview page, so we do not know whether this applies
  to ordinary Play users or only to developers. If it applies to users, almost nobody could use the
  feature.
- **Model:** EmbeddingGemma 2 (`embedding_gemma_v2`), managed by AICore, so it is not in the APK.
  The sample falls back to `embedding_gemma_v1` (text only). Deprecation dates are exposed through
  `getMetadata()`.
- **Calls:**
  - `EmbeddingGeneration.getEmbeddingModels("embedding_gemma_v2")` returns the model.
  - `checkStatus()` returns `UNAVAILABLE`, `DOWNLOADABLE` or `DOWNLOADING`.
  - The app starts the download itself with `download()`, then calls `warmup()`.
  - `generateEmbedding(EmbeddingRequest(Content(listOf(TextPart(text)))))` returns a `FloatArray`.
- **Input and output:**
  - 256-token input limit, with longer input truncated. A headline fits.
  - 768 dimensions, or 128, 256 or 512 on request.
  - The page says a truncated vector is L2-normalized. It does not say whether the full vector is.
- **Not documented:** a batch call (the sample embeds one item at a time), a clustering task type,
  the download size, and whether it can be used without AppSearch. `generateEmbedding` returns a
  plain array, so doing so should work.
- **Devices:** the page gives no device list. It says only that the device supports AICore, that
  most such devices use an NPU-accelerated model, and that the rest fall back to a CPU model. The
  AICore help page says Android 14 or higher.
- **Background use:** allowed for embeddings. Google suggests WorkManager with charging and idle
  constraints.
- **Quota:** limits exist and are looser while charging. No numbers are given. `BUSY` means retry
  with backoff. `PER_APP_BATTERY_USE_QUOTA_EXCEEDED` means wait for `retryDelay`, or an hour if it
  is zero.

### ML Kit Prompt API (`genai-prompt`), for the titles and summaries

- **Stage:** `com.google.mlkit:genai-prompt:1.0.0`, which is no longer a beta. Needs minSdk 26 and
  Kotlin 2.0.
- **Model:** Gemini Nano through AICore. The version depends on the device: Pixel 9 is in the Nano 3
  list, and Pixel 10 and 11 are in the Nano 4 list. `getBaseModelName()` reports the version.
- **Context window:** typically about 4,000 tokens for input and output together. `getTokenLimit()`
  reports the real figure. Avoid long outputs.
- **Devices:** an unlocked bootloader is not supported. The device lists are not the same as for
  embeddings, so each feature has to be checked on its own.
- **Language:** an earlier search result said it was validated for English and Korean. We did not
  confirm that on the page.
- **Quota:** a per-app limit exists, with no numbers given.

### Not from Google Play services

LiteRT in Google Play services (`play-services-litert`) supplies only the runtime. We found nothing
saying Play services delivers an embedding model.

## The alternative that was ruled out: bundling EmbeddingGemma

Google publishes EmbeddingGemma 300M as `.tflite` files in the `litert-community` repository on
Hugging Face. The 256-token file is about 179 MB, and the longer ones run to 196 MB. A third-party
LiteRT-LM conversion lists about 171 MB, and the official EmbeddingGemma 2 bundles for the
biomedical model are 164 MB to 487 MB. The owner does not want a model in the APK. Downloading one
instead would add another server for the app to trust, and the file would need pinning and a hash
check under the `supply-chain-hardening` skill.

## Grouping without AI, tried on real headlines

Tried on 2026-12-19 with the 645 articles the owner's phone showed for that day and the day before,
from 82 feeds. A throwaway script weighted the words in each headline and summary by how rare they
were (TF-IDF, with the headline counted twice). An article joined a group when its cosine similarity
to the group's first article reached a threshold:

| Threshold | Groups | Groups across feeds | Cards that could fold away | Largest group |
| --- | --- | --- | --- | --- |
| 0.25 | 82 | 70 | 142 | 9 |
| 0.30 | 75 | 62 | 120 | 7 |
| 0.35 | 66 | 55 | 98 | 7 |
| 0.40 | 59 | 51 | 82 | 6 |
| 0.50 | 41 | 35 | 54 | 6 |

- **The overlap is real.** At 0.30, about 19% of the cards could fold into another one. Major
  stories formed groups of five to seven cards from different feeds.
- **Some matches are one article published twice:** wire stories that several sites republish, and a
  site's section feed that repeats its main feed.
- **It makes mistakes.** At 0.30 it paired two articles in a series about different kinds of apps,
  and two unrelated shootings.
- **What this doesn't show.** The groups at 0.30 were skimmed, not scored, so there's no error rate,
  and nobody counted the stories it missed. It was one evening's news, and nothing ran on a phone.

A first version could use this at a strict threshold, with one card that expands to show the other
sources, so a wrong match never hides an article. A model would then have to beat it to be worth
adding.

## If this comes up again

- Check first whether `genai-embedding` has left preview and whether the Developer Preview
  requirement is gone for ordinary users. The pages we did not read are the `EmbeddingGeneration`
  reference, the AICore Developer Preview page and the quota-bypass section.
- Embeddings have no documented clustering mode, so the similarity threshold would have to be tuned
  on real headlines.
- The grouping should not depend on the LLM. If the Prompt API is unavailable or out of quota, a
  cluster can fall back to its first headline as a title.
- The feature would show only when both APIs report available, and it needs UI for the download
  states and for a run that stops partway.
- The README says which servers the app contacts. It would need a line about on-device AI and the
  AICore download.
- Tell the model to use only the headlines, since a small model can state things they do not say.

## Sources

- [ML Kit Embedding API guide](https://developers.google.com/ml-kit/genai/embedding/android)
- [ML Kit Prompt API, get started](https://developers.google.com/ml-kit/genai/prompt/android/get-started)
- [ML Kit GenAI APIs overview](https://developers.google.com/ml-kit/genai)
- [ML Kit GenAI Prompt API alpha announcement](https://android-developers.googleblog.com/2025/10/ml-kit-genai-prompt-api-alpha-release.html)
- [AICore help page](https://support.google.com/android/answer/17065362)
- [LiteRT-LM embedding models](https://developers.google.com/edge/litert-lm/embedding_models)
- [EmbeddingGemma launch post](https://developers.googleblog.com/en/introducing-embeddinggemma/)
- [litert-community/embeddinggemma-300m on Hugging Face](https://www.huggingface.co/litert-community/embeddinggemma-300m/tree/main)
- [LiteRT in Google Play services](https://developers.google.com/edge/litert/android/play_services)
