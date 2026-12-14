# Factory Tycoon

Jogo de gerenciamento e construção de fábricas (tycoon isométrico 2D) para Android, feito em Java puro — sem Gradle, sem AndroidX, sem bibliotecas externas.

Comece com uma oficina e transforme-a em um império industrial: compre terrenos, construa máquinas, produza cadeias de produtos em 5 etapas (Madeira, Metal, Alimentos, Eletrônicos e Tecnologia Avançada/Robótica), venda automaticamente, contrate funcionários, pesquise tecnologias, melhore máquinas, cumpra missões e automatize com esteiras. Sem sistema de energia, conforme o design.

## ⬇️ Baixar o jogo

**[📥 Baixar a versão mais recente (v3.1)](https://github.com/oslikgt-star/factory-tycoon/releases/latest/download/factory-tycoon-v3.1.apk)**

| Versão | Release | APK direto |
|---|---|---|
| **v3.1** (atual) | [v3.1](https://github.com/oslikgt-star/factory-tycoon/releases/tag/v3.1) | [factory-tycoon-v3.1.apk](https://github.com/oslikgt-star/factory-tycoon/releases/download/v3.1/factory-tycoon-v3.1.apk) |
| v2.7 | [v2.7](https://github.com/oslikgt-star/factory-tycoon/releases/tag/v2.7) | [factory-tycoon-v2.7.apk](https://github.com/oslikgt-star/factory-tycoon/releases/download/v2.7/factory-tycoon-v2.7.apk) |
| v2.4 | [v2.4](https://github.com/oslikgt-star/factory-tycoon/releases/tag/v2.4) | [factory-tycoon-v2.4.apk](https://github.com/oslikgt-star/factory-tycoon/releases/download/v2.4/factory-tycoon-v2.4.apk) |

**Instalação:** baixe o APK, toque nele e confirme a instalação (o Android pode pedir para permitir instalações desta fonte — é seguro, é o próprio jogo). Atualizar por cima de uma versão anterior **mantém seu progresso** (dinheiro, máquinas, estoque).

## Destaques da v3.1 (redesign completo)

- Cenário industrial detalhado: piso de concreto com juntas e rebites, asfalto externo com faixa de risco, parcelas compráveis com borda animada e preço em destaque.
- 11 máquinas redesenhadas com animações próprias (serra, fornalha, engrenagem, martelo, pás do moinho, braço robótico, cúpula tech), fumaça, LEDs de estado e pips de nível.
- Esteiras animadas com roletes e caixas viajando; funcionários cartunescos trabalhando junto às máquinas.
- Interface colorida com fundos em gradiente (botões por ação/estado, chips de HUD, painéis azul-escuro com bordas ciano).
- Suporte a teclado (setas/WASD, +/−, Esc, teclas 1–6, C) além do toque/pinch.
- Economia balanceada e validada: margens por cadeia, paybacks de 333–772s, bônus de venda com teto anti-arbitragem, curva de melhorias e salários revisados.

## Como jogar

1. Compre matéria-prima no Mercado (tocando no saldo/HUD).
2. Construa máquinas em parcelas suas (comece com a Serraria, $150) e veja produzir — "OCIOSA" significa sem insumos.
3. Produtos finais são vendidos automaticamente; reinvista em pesquisas, terrenos, funcionários e melhorias.
4. O progresso salva automaticamente (não há produção/salário offline).

## Estrutura

```
AndroidManifest.xml
app.properties            (versionCode/versionName/minSdk)
java/com/buddyapps/factorytycoon/
  MainActivity.java       (UI, canvas isométrico, produção, painéis, save)
  GameData.java           (dados: recursos, máquinas, pesquisas, missões, economia)
res/drawable/             (fundos gradiente da interface + ícone vetorial)
factory-tycoon.apk        (APK compilado da versão atual)
```

## Compilar (on-device, sem Gradle)

Requer o toolchain do Buddy (JDK 17, aapt2, d8, apksigner) e o Android SDK em `~/android-sdk`. A partir da pasta do projeto:

```bash
bash ~/.buddy/work/.claude/skills/android-app/build-apk.sh ~/.buddy/work/<projeto>
```

Isso gera `build/app.apk`, assinado e pronto para instalar. Observação: se o caminho da pasta tiver espaços, crie um symlink em `/tmp` apontando para o projeto e compile por ele.

## Versão

Atual: **3.1** (versionCode 11, minSdk 26). Redesign visual completo estilo tycoon low-poly 3D: mundo de grama com árvores e plataforma de concreto, máquinas extrudadas grandes e distintas por tipo, câmera próxima no bloco possuído, HUD em barra com chips e dock inferior compacto — sem mudar economia, sistemas ou o save. A v2.7 havia corrigido a tela em branco da v2.5 (espaçador do HUD esticando a altura).
