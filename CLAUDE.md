## Objetivo e Arquitetura Alvo

Reestruturar os caminhos críticos de CPU, GPU, RAM, armazenamento eMMC e multithreading do FossifyOrg/Gallery visando fluidez de 60/120 fps, carregamento quase instantâneo (< 100 ms para os primeiros pixels) e uso mínimo/previsível de RAM em aparelhos modestos (4 GB de RAM / heap ART 192–256 MB, eMMC lento sob FUSE, CPU quad/octa-core fraca e 1–2 decoders de vídeo por hardware), com alvo mínimo no Android 10 (API 29+).

## Em vez de força bruta, o plano combina quatro pilares:

1. Zero-GC em caminhos quentes: comparador alfanumérico ASCII sem alocações (FastAlphanumericComparator), agrupamento de datas por cache de intervalo Long sem Calendar (FastDateBucketer), cache de durações (DurationFormatCache), SparseIntArray O(1) nos adapters, ViewBinding cacheado por tag no ViewHolder e RequestOptions imutáveis reutilizados.

2. Hardware-First (GPU & Android 10+): ContentResolver.loadThumbnail() com CancellationSignal, recorte arredondado na GPU via ViewOutlineProvider (destravando Bitmap.Config.HARDWARE, RGB_565 e cache JPEG no disco em vez de PNG), ImageDecoder/AnimatedImageDrawable, SurfaceView HWC zero-copy, filtros na GPU com ColorMatrixColorFilter e EditorDrawCanvas em O(1).

3. Multithreading disciplinado & Sync Delta O(delta): pools dedicados para eMMC, escrita serializada no SQLite e CPU (sempre preservando cores livres para UI/RenderThread), sincronização incremental via MediaStore.getGeneration() / GENERATION_MODIFIED (API 30+) e BUCKET_ID, eliminando os 5 scans completos, FUSE e polling de 3 s. Mainthread nunca deve ser travada por algo.

4. Teto rígido de memória & Busca instantânea: Room v11 com WAL forçado + PRAGMA mmap_size + synchronous = NORMAL + índices COLLATE NOCASE + busca FTS4 unicode61 (< 15 ms, < 2 MB RAM), Paging 3 (~240 itens em RAM) e ViewPager2 com pool de 1 único ExoPlayer (buffer 8 MB).