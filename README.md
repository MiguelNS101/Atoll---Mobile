# Atoll — Mobile (Android)

Gerenciador **offline-first** nativo para Android de **Ilhas de Abas**, **Favoritos**, **Sincronização BYOB com E2EE** e **Hub de Transferência de Arquivos em LAN/Tailscale**.

Projetado para atuar tanto de forma independente quanto como **servidor e banco de dados local principal** em tempo real junto à versão Web/Extensão do ecossistema Atoll.

> **Ecossistema Atoll**
> - **Versão Web / Extensão de Navegador:** [MiguelNS101/Atoll---Web](https://github.com/MiguelNS101/Atoll---Web)
> - **Versão Mobile (Android — este repositório):** [MiguelNS101/Atoll---Mobile](https://github.com/MiguelNS101/Atoll---Mobile)

---

## Principais Recursos

### Ilhas de Abas & Biblioteca Offline-First
- **Ilhas de Abas (Tab Islands):** organize links em ilhas ativas ou estacionadas com paleta de 8 cores por tema, alternância entre **Lista e Grid**, **reordenação arrastável** e importação/exportação `.json` (individual ou de todas as ilhas).
- **Biblioteca & Smart Organizer (Offline):** categorização automática por regras locais e domínios sem sobrescrever pastas personalizadas, limpeza automática de parâmetros de rastreamento (`utm_*`, `fbclid`, etc.) e busca global instantânea em ilhas, abas e favoritos.
- **Backup & Migração:** importe e exporte acervos completos em **Netscape HTML** (compatível com navegadores) ou **JSON v2** via seletor nativo do Android (armazenamento local ou Google Drive).

### Compartilhamento Nativo Multi-Link (Share Targets)
O Atoll registra dois atalhos dedicados no menu **Compartilhar** do Android — ambos compatíveis com compartilhamento de **1 link** ou **múltiplos links/grupos de abas de uma vez** (`ACTION_SEND`, `ACTION_SEND_MULTIPLE` e `ClipData`):
- **Salvar Favorito:** captura silenciosa direto para o cofre local sem tirar você do navegador ou app atual.
- **Enviar para Ilha:** abre um *BottomSheet* rápido sobre o navegador para escolher uma ilha existente ou criar uma nova ilha já preenchida com o nome do grupo (ou domínio predominante) e lista revisável de links.

### Celular como Servidor Principal (LAN / Tailscale) & Hub de Arquivos
- **Servidor HTTP/WebSocket Embarcado:** inicie o servidor pela aba **Dispositivos** ou direto pelo **Quick Settings Tile** (*Atoll Servidor*) na barra de notificações.
- **Pareamento Instantâneo (`atoll://pair`):** gera QR Code e link público com fallback automático entre Wi-Fi local e Tailscale (com suporte a PIN opcional — segredos e senhas nunca trafegam no QR Code).
- **Hub de Transferência de Arquivos:** envie e receba arquivos entre celular e PC diretamente pela rede local, sem depender da nuvem.

### Sincronização BYOB & Criptografia Ponta a Ponta (E2EE)
- **Motor Offline-First (Outbox + LWW + Tombstones):** compatível byte-a-byte com o [Atoll Web](https://github.com/MiguelNS101/Atoll---Web).
- **Provedores Suportados:** LAN / Tailscale, Supabase, Firebase e GitHub Gist — ou modo 100% local.
- **E2EE Compatível com Web Crypto API:** `PBKDF2-HMAC-SHA256` (600.000 iterações) + `AES-256-GCM`, utilizando apenas APIs nativas (`javax.crypto`). A senha mestra permanece exclusivamente em memória volátil.

### Aparência, Widget & Auto-Atualizador
- **Temas Baseados em Tokens:** *Clean Light*, *Clean Dark* e *Cyber Neon (TUI)* com alternância rápida.
- **Widget 4×1 na Tela Inicial:** acesso direto à busca global, captura rápida de favorito, aba de Dispositivos e contadores do cofre.
- **Auto-Atualizador via GitHub Releases:** verifica novas versões SemVer diretamente nas Releases de `MiguelNS101/Atoll---Mobile`, baixa o APK com barra de progresso e aciona o instalador nativo do Android.

---

## Instalação

1. Acesse a aba [**Releases**](https://github.com/MiguelNS101/Atoll---Mobile/releases) deste repositório.
2. Baixe o APK mais recente (`Atoll-android-vX.Y.Z-release.apk` quando assinado, ou `-debug.apk`).
3. Instale no seu dispositivo Android (Android 7.0 / API 24 ou superior).
4. Para futuras atualizações, use o botão **Verificar agora** em **Ajustes → Atualizações (GitHub Releases)** dentro do próprio app.

---

## Pareando com o Atoll Web (PC)

Para sincronizar suas ilhas e favoritos em tempo real com a extensão de navegador [Atoll Web](https://github.com/MiguelNS101/Atoll---Web):

1. No Android, abra a aba **Dispositivos** e toque em **Ligar Servidor** (ou ative o bloco **Atoll Servidor** nas Configurações Rápidas).
2. Escolha a prioridade de rede (**Wi-Fi Local** ou **Tailscale**) e, se desejar, defina um **PIN de acesso**.
3. No **Atoll Web**, escaneie o **QR Code** exibido no celular ou cole a URI `atoll://pair` copiada.
4. *(Opcional)* Se usar E2EE, informe a mesma senha mestra nos dois dispositivos.

---

## Arquitetura & Stack Técnica

- **Linguagem & UI:** Kotlin, Jetpack Compose, Material Design 3 (Edge-to-Edge, layout adaptativo e tokens visuais próprios).
- **Persistência Local:** Room (SQLite + Outbox de sincronização) e Jetpack DataStore.
- **Rede & Servidor Embarcado:** Ktor Client (CIO) e Ktor Server (Netty/CIO + WebSockets).
- **QR Code & Câmera:** ZXing Core (geração) + CameraX / ML Kit Barcode (leitura).
- **Testes:** JUnit 4 + Robolectric (testes unitários, vetores de compatibilidade E2EE/Import/Export, banco Room, servidor LAN e Manifest).

### Estrutura de Pacotes (`app/src/main/java/com/example/`)

| Pacote | Responsabilidade |
| --- | --- |
| `core/` | Lógica pura JVM (zero imports `android.*`): normalização de URLs, parser de compartilhamento multi-link, UUIDv7, SemVer, Smart Organizer e import/export HTML/JSON |
| `data/` | Banco Room (`AtollDatabase`, DAOs, `OutboxRepository`), casos de uso e preferências em DataStore |
| `lan/` | Servidor LAN/Tailscale embarcado, `ForegroundService`, Quick Settings Tile e Hub de Arquivos |
| `sync/` | `CryptoVault` (E2EE AES-256-GCM), `PairingUriCodec` (`atoll://pair`), `SyncEngine` e drivers BYOB |
| `ui/` | Telas Compose (`Ilhas`, `Biblioteca`, `Dispositivos`, `Ajustes`), temas, Share Targets e diálogos |
| `update/` | Cliente de Releases do GitHub (`GitHubReleaseUpdater`) e instalador nativo via `FileProvider` |
| `widget/` | Widget 4×1 da tela inicial |

---

## Compilação e Testes Locais

### Pré-requisitos
- **JDK 21** (Temurin ou compatível)
- **Android SDK** (`compileSdk 36`, `minSdk 24`)

### Comandos

```bash
# Executar toda a suíte de testes unitários e Robolectric
./gradlew :app:testDebugUnitTest

# Compilar o APK de Debug
./gradlew :app:assembleDebug

# Compilar com versão SemVer explícita
ATOLL_VERSION=1.0.0 ./gradlew :app:assembleDebug
```

Os APKs gerados ficam em `app/build/outputs/apk/debug/` (e `release/` quando compilado com assinatura de release).

---

## CI/CD & Releases Automáticas

O workflow [`.github/workflows/android-release.yml`](.github/workflows/android-release.yml) executa automaticamente a cada push em `main`/`master` (ou manualmente via `workflow_dispatch`):

1. Calcula a próxima versão SemVer a partir da última tag `v*` e dos commits (*Conventional Commits*: `BREAKING CHANGE`/`!:` → `major`, `feat:` → `minor`, demais → `patch`).
2. Executa `:app:testDebugUnitTest` e gera o APK de debug versionado com `ATOLL_VERSION`.
3. Se os **GitHub Actions Secrets** abaixo estiverem configurados no repositório, também compila e anexa o **APK de Release assinado** (com assinatura fixa para permitir atualizações por cima via auto-atualizador sem perder dados):
   - `KEYSTORE_BASE64`
   - `KEYSTORE_PASSWORD`
   - `KEY_ALIAS`
   - `KEY_PASSWORD`
4. Publica automaticamente a Release no GitHub com os APKs e notas geradas.

---

## Projetos Relacionados

- **[Atoll Web](https://github.com/MiguelNS101/Atoll---Web)** — Extensão de navegador e cliente Web para gerenciar Ilhas de Abas, Favoritos e sincronizar em tempo real com o Atoll Mobile.
