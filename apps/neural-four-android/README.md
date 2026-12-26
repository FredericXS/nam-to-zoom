# Neural Four para Android · 0.4.0

[Baixar atualização](../../release/NeuralFour-0.4.0.apk) · [Leitor 0.1.0](../../release/NeuralFour-0.1.0.apk)

O leitor 0.1.0 identificou uma G1X FOUR 2.00 pelo MIDI USB no Galaxy Tab S9 FE
com Android 16 e obteve duas leituras idênticas do índice com os CRCs válidos.
A versão 0.2.1 mantém o MIDI nativo, espera até seis segundos pela porta e
consulta a lista de dispositivos MIDI mesmo que a lista USB esteja vazia.

O Android 0.2.1 instalou IR CAB e verificou o índice e os dois arquivos
em uma G1X FOUR 2.00. Com três slots vazios, o patch VXTB3 → IR CAB
mostrou PROCESS OVERFLOW. A versão 0.3.0 oferece um segundo gabinete,
IR Lite. **O usuário confirmou áudio com VXTB3 → IR Lite sem PROCESS OVERFLOW.**
A reinicialização foi confirmada com o VXTB3 sozinho. A versão 0.4.0
e os amplificadores adicionais ainda aguardam teste físico.
Uma interrupção ao substituir o índice ou um módulo incompatível pode impedir
a inicialização da pedaleira. A cópia de segurança não garante recuperação.

## Adicionar outra captura pelo tablet

1. Atualize o APK sobre a instalação atual. Você pode tocar em **Escolher captura**
   sem a pedaleira. Use um `.nam` Compact de 3 canais, 14 camadas e 659 pesos a
   44,1 kHz ou o `N2ZBANK.ZD2` de um único modelo Compact gerado pelo nam2zoom
   v1.2.3. Um original de 48 kHz exige treino externo. No desktop, deixe
   Cabinet IR vazio e selecione o arquivo de saída em Converted_NAM/Compact.
2. Confira o nome e a identificação dos pesos. Para um arquivo NAM, use um
   nome curto. Os primeiros cinco caracteres alfanuméricos viram o rótulo.
3. Com alimentação estável, selecione um patch original, desligue AUTO SAVE,
   silencie a saída e conecte o OTG. Toque em **Consultar pedaleira**.
   São necessários o VXTB3 da primeira instalação e 36.810 bytes livres.
4. **Revisar instalação** mostra o nome do novo AMP. Só se aceitar o risco de
   falha de inicialização, digite `INSTALAR NAM` e toque em **Instalar**.
   Mantenha a alimentação, o app em primeiro plano e o USB conectado.
5. Aguarde **NAM INSTALADO**. Se a gravação falhar, não repita nem reinicie.
   Mantenha a conexão e a alimentação, copie o relatório e exporte a cópia.
6. Em outro patch, teste o novo AMP seguido de **IR Lite**, com volume baixo.
   Deixe os outros três slots vazios. Use um amplificador por vez. Mantenha
   o patch do VXTB3 intacto e não salve o teste até conferir o áudio.

As posições N2 a N5 são entradas de catálogo. O app usa a primeira livre
entre N2ZAM2.ZD2 e N2ZAM5.ZD2 com IDs de 0x04001987 a 0x04001C87.
A importação é local, limitada a 4 MiB. O aplicativo lê somente os pesos
e o rótulo do banco compatível. O código do amplificador vem do VXTB3
com SHA-256 verificado na própria pedaleira. Os pesos são comparados com
os dos amplificadores já instalados para impedir duplicatas. O app bloqueia
um arquivo de destino preexistente, salva o índice anterior e o previsto
e relê os módulos após a gravação. A cópia contém dados pessoais da captura.
A inclusão não altera patches. Não há remoção automática nesta versão.

## IR Lite com o VXTB3 e o IR CAB já instalados

1. Descarte as alterações do patch em sobrecarga, selecione um patch original,
   desligue AUTO SAVE e silencie o amplificador. Mantenha a alimentação estável.
2. Atualize sobre o APK 0.2.1 e toque em **Consultar pedaleira**. O app lê
   o IR CAB instalado pelo USB, confere o molde e o CRC e prepara a versão
   curta sem gravar. Não precisa selecionar o WAV novamente.
3. Confira a energia preservada. O corte pode alterar o timbre, especialmente
   nos graves. A porcentagem de energia não mede a semelhança perceptiva.
4. **Revisar instalação do IR Lite** abre a confirmação. Só se aceitar o
   risco de falha de inicialização, digite `INSTALAR LITE` e toque em
   **Instalar**. Mantenha o app aberto, a pedaleira ligada e o USB conectado.
   O instalador adiciona N2ZLIT.ZD2 e atualiza o catálogo. Verifica o VXTB3
   e o IR CAB originais antes e depois da operação. O novo efeito tem ID
   0x05001887 e ícone com a letra L. A versão original continua disponível.
5. Espere **IR LITE INSTALADO**. Se houver falha durante a gravação,
   preserve a conexão e a alimentação, não repita e copie o relatório.
6. Use apenas NAM VXTB3 → IR Lite, com os três outros slots vazios. Retire
   IR CAB do patch. Comece com volume externo baixo, alterne o bypass do
   Lite e ajuste Level. Não salve no primeiro teste. Se houver travamento,
   ruído anormal ou sobrecarga, silencie a saída e interrompa o teste.

| Recurso | IR CAB | IR Lite |
| --- | ---: | ---: |
| Amostras a 44,1 kHz | 1.536 | 512 |
| Janela | 34,83 ms | 11,61 ms |
| Multiplicações do FIR a cada 16 amostras, em regime | 24.576 | 8.192 |
| Histórico em bytes | 6.144 | 2.048 |
| Reserva declarada do gabinete | 120 | 48 |
| Total declarado com o VXTB3 | 270 | 198 |

O módulo Lite usa a rotina C recompilada para 512 amostras. O app aplica
meia janela de cosseno às últimas 32 amostras, limita o ganho e recusa
a conversão se restar menos de metade da energia. A reserva de 48 é
experimental. A escala linear do filtro daria 40 e foram acrescentadas
8 unidades para o custo fixo. Isso não mede a carga real. O orçamento de
270 do SDK corresponde ao MS-70CDR+, sem confirmação para a G1X FOUR.

Para gerar o molde com StompHacks e TI CGT 8.3.1, defina
`NAM2ZOOM_STOMPHACKS` e `G1X_TI_CGT` e rode, na raiz do projeto,
`python release/build_g1x_ir_lite.py /tmp/ir-lite-build` com uma pasta nova.
Verifique o SHA-256 e a posição dos coeficientes antes de atualizar o APK.

## Correção da consulta de presença

A versão 0.2.0 podia parar com “Resposta de presença incerta” antes de
gravar qualquer arquivo. O simulador usa o marcador 01 na posição 4.
O programa para Windows lê o código nos cinco bytes finais da resposta.
A versão 0.2.1 usa esses cinco bytes e registra no relatório o tamanho da
mensagem, o marcador e o código para cada consulta de presença.

O app exige uma resposta de arquivo presente para o índice. Consulta também
um nome de referência (NFCK021.ZD2) que deve estar ausente. O instalador
não cria esse arquivo. Se o nome de referência existir, se o gabinete
já estiver presente ou se os códigos de ausência divergirem, o app para
antes de gravar. Os testes com formatos alternativos usam mensagens
simuladas. O relatório da versão anterior não continha a resposta USB bruta.

## Consulta e preparo local

1. Instale o APK sobre a versão anterior, sem apagar os dados do aplicativo.
2. Feche outros apps MIDI e alimente a Zoom de forma estável. Deixe apenas uma
   Zoom conectada ao tablet pelo OTG com cabo de dados. Use o modo normal.
3. Toque em **Consultar pedaleira**. O app verifica o firmware, o espaço livre e
   a igualdade de duas leituras de FLST_SEQ.ZT2. O indicador de NAM reconhece
   a entrada no catálogo. A instalação verifica também o módulo completo.
4. Toque em **Escolher WAV** para selecionar um IR de gabinete no Android.
   A conversão local também funciona antes da consulta. Nenhuma dessas etapas
   grava na pedaleira. O WAV original fica intacto.

Use WAV RIFF mono, PCM 16, 24 ou 32 bits ou float 32, até 10 MiB e 500 ms.
Taxas aceitas de 44,1, 48, 88,2 e 96 kHz. O conversor Java reamostra para
44,1 kHz com sinc janelada. Os resultados de reamostragem podem diferir do
SciPy no Windows. O leitor remove até 10 ms de silêncio inicial. O limite é
de 1.536 coeficientes (34,83 ms). Se a cauda descartada ultrapassar 1% da
energia, o programa recusa o arquivo. Ele atenua picos da resposta acima
de ganho unitário e mostra o ajuste antes de gravar.

## Primeiro IR CAB em uma pedaleira sem gabinete personalizado

Apenas para a G1X FOUR 2.00 com o NAM VXTB3 do primeiro teste. São necessários
28.630 bytes livres. Use um patch de fábrica e AUTO SAVE desligado. Silencie
o amplificador, mantenha o tablet carregado e a alimentação da Zoom estável.

**Revisar instalação do IR** abre a confirmação. Só digite `INSTALAR IR` e
toque em **Instalar** se aceitar os riscos. Mantenha o app em primeiro plano.
Não desconecte, bloqueie a tela ou desligue a pedaleira.

O instalador verifica o SHA-256 do VXTB3 e o catálogo consultado. Simula a
inclusão reversível de uma entrada em CABINET. Confere a disponibilidade do
nome N2ZCAB.ZD2, salva os índices anterior e previsto e o gabinete no tablet,
grava o gabinete e confere seus bytes antes de substituir o índice. Confere
novamente os dois efeitos e o índice ao final. Não grava patches ou firmware.
Não instala outros NAM, não substitui um IR existente e não oferece remoção.

Se houver falha depois de iniciar a gravação, mantenha alimentação e USB,
não reinicie e não repita a operação. Copie o relatório completo. Use
**Exportar cópia da instalação** para preservar o ZIP privado no tablet.
A desinstalação do app apaga sua cópia interna. Preserve também o plano
do VXTB3 criado no Windows.

Após a instalação, siga o procedimento de IR Lite no início deste guia.
O controle Level do IR inicia em 50. Compare o som com o gabinete ligado e
desligado. Não salve o patch durante o primeiro teste. Se aparecer PROCESS
OVERFLOW, ocorrer travamento ou ruído forte, silencie a saída e pare o teste.

## Privacidade

Sem permissão de internet ou de leitura geral do armazenamento. A escolha
de um arquivo usa o seletor do Android. O relatório copiável lista o modelo
do tablet, a versão do Android, identificadores de produto e interfaces USB,
totais, estado da leitura e hashes. O aplicativo não lê números de série.
O APK inclui somente moldes de gabinete com todos os coeficientes zerados. Não contém a captura nem o IR pessoal.

## Compilação e testes

Primeiro gere o molde com o comando de compilação do IR Lite descrito acima. O arquivo gerado fica fora do Git. O script `release/empty_cab_templates.py` prepara os dois moldes vazios para o APK.

Use Python 3, JDK 21, Android SDK Platform 35, Build Tools 35.0.0 e zip. A partir desta pasta,
defina ANDROID_JAR como caminho absoluto para android.jar e BUILD_TOOLS como pasta
das ferramentas. Defina FOUR_KEYSTORE e FOUR_PASS com uma chave privada própria e
sua senha fora do repositório. Execute `./build.sh`. O Android exige a mesma chave
para atualizar um app já instalado. O APK experimental usa assinatura própria.

O teste local usa o simulador mock_pedal do SDK de desenvolvimento, o leitor Python
do projeto e uma cópia pré-NAM de um catálogo da G1X FOUR. Adicione as pastas
tools-pedal, tools e zoom-zt2 do StompHacks ao PYTHONPATH, com construct e mido
disponíveis. Rode `python tests/replay.py /caminho/FLST_SEQ.ZT2`. O teste compara
as mensagens enviadas e as interpretações do catálogo com o leitor Python. Também
injeta erros de modelo, firmware, espaço e CRC. Não abre portas físicas e não
inclui o catálogo no APK. A interface gráfica e o driver USB requerem teste Android.

SHA-256 do certificado experimental

`bdafb3e03a1c9534110593f616269cb40ecb3bfa592ed14144e492e63e87233f`

O teste `python tests/trial.py` verifica o conversor com NumPy e SoundFile.
Adicione o caminho de um plano privado do VXTB3 como argumento para executar
as transferências com o simulador do SDK de desenvolvimento. O pacote
G1X-IR.pyz do repositório fornece o molde durante a compilação. A assinatura
da versão 0.4.0 é a mesma usada em 0.3.0.

Para o teste do importador JVM, rode `python tests/imports.py /caminho/android-json.jar`
com o org.json compatível com Android (por exemplo, com.vaadin.external.google
android-json 0.0.20131108.vaadin1). O app usa o org.json nativo do sistema.
A simulação com o plano privado cobre 62 casos de transferência. O segundo
argumento opcional de trial.py aceita 659 pesos float32 little-endian para
testar uma captura alternativa. Nenhuma simulação grava na pedaleira.
