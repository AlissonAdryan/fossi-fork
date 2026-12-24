# Planejamento — Limpeza Automática da Lixeira e Localizador de Duplicatas

Duas funções novas para a galeria, seguindo os pilares do `CLAUDE.md`: nada na Main Thread, I/O disciplinado no eMMC, RAM previsível e nenhum risco para os arquivos do usuário.

**Ordem:** Fase 1 (lixeira) → Fase 2 (duplicatas) → Fase 3 (verificação). A Fase 2 depende da Fase 1, porque as cópias excluídas vão para a lixeira e passam a ter prazo.

---

## Fase 1 — Limpeza Automática da Lixeira após 30 Dias

**Objetivo:** apagar de vez o que está na lixeira há 30 dias ou mais, mesmo sem abrir o app, deixando o prazo visível e podendo ser desligado.

### Situação atual
- Existe uma limpeza oculta em `MainActivity.checkRecycleBinItems()`, que só roda ao abrir a tela principal.
- Se o arquivo já não existe, o registro fica para sempre na lixeira (`delete()` devolve `false`).
- O caminho vindo do banco não é validado antes de apagar.
- Pastas vazias se acumulam no armazenamento interno.

### 1. Núcleo
- **[NOVO] `RecycleBinCleaner.kt`** (`helpers/`)
  - Regras puras e testáveis: `getExpirationCutoff(now)` e `getDaysLeft(deletedTS, now)`.
  - `purge(context)`: única implementação da limpeza, usada pelo worker e pela abertura do app.
  - Só apaga o que estiver **dentro** da pasta da lixeira (caminho canônico); qualquer outro registro é ignorado.
  - Arquivo já inexistente → remove só o registro. Falha ao apagar → mantém o registro e tenta no dia seguinte.
  - Remove pastas que ficaram vazias, sem nunca subir além da raiz da lixeira.
  - Trabalha em blocos, sob a mesma trava usada ao mover e restaurar itens.
- **`MediumDao.kt`:** trocar `getOldRecycleBinItems()` por uma consulta só de caminhos que usa o índice de `deleted_ts`.

### 2. Agendamento
- **[NOVO] `RecycleBinCleanupWorker.kt`** (`jobs/`): `PeriodicWork` diário e único, com bateria não baixa.
- **`MainActivity.kt`:** agenda o trabalho e mantém a limpeza ao abrir (no máximo 1× por dia), para aparelhos cujo fabricante bloqueia tarefas em segundo plano.
- Desligar a opção ou a lixeira cancela o agendamento.

### 3. Interface
- **Configurações → Lixeira:** chave "Excluir itens automaticamente após 30 dias", **ligada por padrão** (é o comportamento atual), incluída em exportar/importar.
- **Dentro da lixeira:** cada item mostra quantos dias faltam. Rótulos em cache, sem custo nas outras pastas.

---

## Fase 2 — Localizador de Duplicatas

**Objetivo:** encontrar arquivos **idênticos byte a byte** lendo o mínimo possível do eMMC, e excluir as cópias sem nunca perder a última.

### 1. Motor em funil
- **[NOVO] `DuplicateScanner.kt`** e **`FileHasher.kt`** (`helpers/`). Cada etapa só recebe o que sobrou da anterior:

| Etapa | O que faz | Custo |
|---|---|---|
| 1. Tamanho | SQL no Room: só tamanhos que se repetem | nenhuma leitura de arquivo |
| 2. `stat` | Confirma tamanho real; descarta sumidos e o mesmo arquivo visto por dois caminhos (mesmo inode) | 1 chamada por candidato |
| 3. Hash rápido | SHA-256 dos primeiros e últimos 16 KB | até 32 KB por candidato |
| 4. Hash completo | SHA-256 do arquivo inteiro, só dos que ainda empatam | leitura sequencial |

- 2 a 3 leitores (`DeviceTierProfile.batchIoParallelism`), 1 buffer fixo por leitor e prioridade de segundo plano. RAM não depende do tamanho dos vídeos.
- Dispatcher próprio em `GalleryDispatchers`, para não travar sincronização nem miniaturas.
- Pode ser interrompido a qualquer momento; o que já foi encontrado continua na tela.

### 2. Cache de hashes
- **[NOVO] `FileHash.kt`** (`models/`), **`FileHashDao.kt`** (`interfaces/`) e **Room v12** (`MIGRATION_11_12`, só cria uma tabela).
- Validade por tamanho, data de modificação e `ctime`. Só a data de modificação não basta: o próprio app pode girar uma foto preservando a data e o tamanho.
- Cartões SD podem não guardar o `ctime` (FAT/exFAT): neles o hash rápido é sempre refeito antes de confiar no cache.
- Registros de arquivos que não existem mais são removidos ao fim de cada busca.

### 3. Tela
- **[NOVO] `DuplicatesActivity.kt`**, **`DuplicatesViewModel.kt`**, **`DuplicatesAdapter.kt`** e **`DuplicatesRemover.kt`**; entrada "Localizar duplicatas" no menu principal.
- Grupos ordenados pelo espaço que liberam. Toque na miniatura abre; toque na linha seleciona.
- **"Selecionar cópias"** marca todas menos a melhor de cada grupo: favorita → pasta DCIM → mais antiga → caminho mais curto.
- Nada vem marcado de início. A busca sobrevive à rotação e é cancelada ao sair.
- Respeita pastas excluídas, ocultas e protegidas por senha.

### 4. Segurança ao excluir
- Impossível marcar todos os arquivos de um grupo: sempre sobra um.
- Antes de excluir, confere de novo (`stat`) as cópias **e** o arquivo que fica. Se algo mudou, aquele grupo é ignorado.
- Usa a lixeira e a proteção por senha já existentes, sempre com confirmação e opção de pular a lixeira.
- Se o usuário negar a permissão do sistema, a cópia feita na lixeira é desfeita. Se houver dúvida, a cópia é mantida e expira sozinha.

### Fora do escopo
- Fotos apenas parecidas (recomprimidas, redimensionadas): exigem decodificar toda a galeria e geram falsos positivos.
- Arquivos em USB OTG.

---

## Fase 3 — Verificação

- **Testes unitários:** prazo e dias restantes; limpeza com arquivo ausente, caminho fora da lixeira e pastas vazias; hash de arquivos pequenos, do limite de 32 KB e grandes; funil completo, cache válido e inválido, mesmo inode e cancelamento; escolha do arquivo que fica; regra de nunca marcar todos.
- **Migração 11 → 12:** SQL conferido contra o esquema gerado pelo Room e executado em SQLite com dados.
- **Build:** testes, detekt, lint comparado à baseline (nenhum problema novo), release com R8 e flavor gplay.
- **Manual, no aparelho:** excluir com e sem lixeira, negar a permissão do sistema, girar a tela durante a busca e repetir a busca para confirmar o ganho do cache.
