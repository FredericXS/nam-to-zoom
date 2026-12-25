# Neural Four para Android · 0.1.0

[Baixar o APK de teste](../../release/NeuralFour-0.1.0.apk)

Primeira consulta por USB OTG, destinada ao Samsung Galaxy Tab S9 FE e à Zoom G1X FOUR
com firmware 2.00. Requer Android 8 ou superior com USB host e serviço MIDI.
A compatibilidade física ainda está em teste. Esta versão consulta a pedaleira
sem instalar ou remover efeitos.

## Primeiro teste

1. Baixe o APK no tablet. Use o instalador de pacotes do Android e confira a origem.
   Se necessário, permita a instalação dessa fonte apenas durante a instalação.
2. Feche outros apps MIDI. Ligue a G1X em modo normal, de preferência com
   alimentação própria. Conecte somente essa Zoom ao tablet pelo adaptador OTG
   e um cabo micro-USB com dados.
3. Aguarde alguns segundos. Abra **Neural Four** e toque em **Consultar pedaleira**.
   O serviço MIDI do Android pode abrir a porta sem uma caixa de autorização USB.
4. Deixe a tela aberta e o cabo conectado até a leitura terminar. Use
   **Copiar relatório** para copiar o resumo ou o erro ao final.

Se a Zoom não aparecer, verifique se o cabo transmite dados e se o conector OTG
está no tablet. Se só a interface USB aparecer, aguarde a inicialização e tente
uma nova consulta com os demais apps MIDI fechados. Não selecione o modo de
atualização de firmware.

## Limites e privacidade

O app só usa portas USB MIDI 1.0 do Android. Não pede acesso à internet, arquivos,
microfone ou localização. O relatório inclui modelo do tablet, versão do Android,
identificadores de produto USB, estado da leitura, totais e SHA-256 do índice.
Fica em memória até o usuário copiar ou fechar a tela. Não expõe números de série.

O protocolo limitado a nove mensagens fixas usa o pedido de identidade, modo PC
temporário, espaço livre e duas leituras de FLST_SEQ.ZT2. Verifica cada bloco por
CRC e exige duas cópias idênticas de 8.502 bytes. Não acessa patches. Os nomes
exibidos são os nomes de arquivo do catálogo. O indicador NAM reconhece a entrada
N2ZBANK.ZD2, sem conferir qual captura está dentro do efeito. O indicador IR CAB
reconhece N2ZCAB.ZD2. Esses indicadores não testam áudio.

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
