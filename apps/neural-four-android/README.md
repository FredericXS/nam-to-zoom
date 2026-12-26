# Neural Four para Android · 0.2.1

[Baixar atualização](../../release/NeuralFour-0.2.1.apk) · [Leitor 0.1.0](../../release/NeuralFour-0.1.0.apk)

O leitor 0.1.0 identificou uma G1X FOUR 2.00 pelo MIDI USB no Galaxy Tab S9 FE
com Android 16 e obteve duas leituras idênticas do índice com os CRCs válidos.
A versão 0.2.1 mantém o MIDI nativo, espera até seis segundos pela porta e
consulta a lista de dispositivos MIDI mesmo que a lista USB esteja vazia.

**A gravação pelo tablet e o áudio do IR ainda não foram testados fisicamente.**
Uma interrupção ao substituir o índice ou um módulo incompatível pode impedir
a inicialização da pedaleira. A cópia de segurança não garante recuperação.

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

1. Instale o APK sobre a versão 0.1.0 ou 0.2.0, sem apagar os dados do aplicativo.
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

## Teste experimental do IR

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

Após a confirmação de instalação, deixe apenas NAM VXTB3 e IR CAB no patch,
nessa ordem, com os outros slots vazios. Comece com o volume externo baixo.
O controle Level do IR inicia em 50. Compare o som com o gabinete ligado e
desligado. Não salve o patch durante o primeiro teste. Se aparecer PROCESS
OVERFLOW, ocorrer travamento ou ruído forte, silencie a saída e pare o teste.

## Privacidade

Sem permissão de internet ou de leitura geral do armazenamento. A escolha
de um arquivo usa o seletor do Android. O relatório copiável lista o modelo
do tablet, a versão do Android, identificadores de produto e interfaces USB,
totais, estado da leitura e hashes. O aplicativo não lê números de série.
O APK contém um molde sintético, sem a captura ou o IR pessoal.

## Compilação e testes

Use JDK 21, Android SDK Platform 35, Build Tools 35.0.0 e zip. A partir desta pasta,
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
da versão 0.2.1 é a mesma usada em 0.1.0.
