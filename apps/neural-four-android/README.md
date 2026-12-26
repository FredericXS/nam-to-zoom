# Neural Four para Android · 0.9.0

[Baixar o APK para Android ARM64](../../release/NeuralFour-0.9.0.apk) · [Versão 0.8.0](../../release/NeuralFour-0.8.0.apk)

A aba **Capturas** converte arquivos NAM no tablet e guarda os resultados em uma
biblioteca privada. A aba **Zoom e IR** mantém o leitor, os relatórios, as cópias
de instalação e os gabinetes. A conversão funciona offline. Para obter um
original que ainda não está no tablet, o app usa uma conexão HTTPS com a Zoom.

## DRIVE 328

A conversão e o ensaio em série já funcionam no computador. O APK e o
módulo da pedaleira são experimentais. O primeiro teste em hardware continua
pendente. O risco de falha de inicialização durante a instalação permanece.

1. Atualize o APK sem desinstalar a versão anterior. Em **Capturas**, selecione
   o modo **Equilibrado**. Use **Importar .nam**, escolha o arquivo original do
   overdrive e marque **DRIVE 328**. A opção Automática mantém o DRIVE de 659
   pesos para originais comuns. O modo de treino controla a duração da
   conversão, sem alterar a carga do modelo escolhido.
2. Confira o resultado de 328 pesos. O app bloqueia a destilação se o ESR
   ultrapassar 5% ou a correlação ficar abaixo de 0,95. Se necessário, tente
   Alta fidelidade. A conversão fica em uma entrada própria da biblioteca.
   Importações diretas de modelos compatíveis não recebem nota de conversão.
3. Para instalar, conecte a G1X FOUR 2.00 com o VXTB3 de referência.
   Confira o destino **L1** a **L4** e a margem de 32.720 bytes livres.
   Leia [as precauções de instalação](#importar-e-instalar) antes de confirmar.
4. Com AUTO SAVE desligado, use um patch de teste e volume baixo.
   Teste primeiro o DRIVE 328 sozinho. Confira áudio, bypass e controles.
   Se funcionar, acrescente apenas **um AMP NAM** depois dele.
   Os outros três slots devem estar vazios, inclusive de efeitos desligados.
   Mantenha o patch sem salvar no primeiro ensaio.
5. Se aparecer PROCESS OVERFLOW, retire o último bloco. Se houver ruído,
   cortes ou travamento, silencie a saída e interrompa o teste. Registre o
   resultado e o relatório. A carga declarada de 240 é uma estimativa.
   A aceitação pelo firmware e a estabilidade de áudio precisam de teste físico.

## AMP e DRIVE

Em **Capturas → Importar .nam**, escolha os arquivos e uma categoria para o lote.
Em **Automática**, o app decide por arquivo. Procura a categoria exportada
pelo Neural Four ou os campos de equipamento e pedal nos metadados. Reconhece
overdrive, distorção, fuzz e boost quando indicados em inglês. Um amplificador
saturado continua em AMP. Quando falta informação, o padrão é AMP. Confira
a categoria antes de instalar, principalmente em arquivos sem metadados.

| Categoria | Grupo da Zoom | Posições novas | Arquivos |
| --- | --- | --- | --- |
| AMP | 04 | N2 a N5 | N2ZAM2.ZD2 a N2ZAM5.ZD2 |
| DRIVE | 03 | D1 a D4 | N2ZDR1.ZD2 a N2ZDR4.ZD2 |
| DRIVE 328 | 03 | L1 a L4 | N2ZLT1.ZD2 a N2ZLT4.ZD2 |

As capturas existentes mantêm a categoria. Nos modelos de 659 pesos, toque em
**AMP** ou **DRIVE** na ficha da captura. O app guarda a escolha e reutiliza os
pesos. Ao reimportar um arquivo em Automática, a escolha salva é preservada.
As mudanças na biblioteca valem para a próxima instalação. Para mover um
NAM já instalado, remova-o em **Efeitos → NAM e IR** e depois instale-o na
nova categoria. A remoção é bloqueada se algum patch salvo usar o módulo.
O VXTB3 fica protegido. Os controles Input, Bass, Treb e Vol são os mesmos
em todos os modelos.

As posições são opções de armazenamento. Dois modelos de 659 pesos no mesmo
patch têm alto risco de PROCESS OVERFLOW. Use o DRIVE 328 para o teste com AMP.
Consulte a
[análise técnica](../../docs/G1X-FOUR.md#dois-nam-em-série).

## Modos de conversão

Em **Capturas**, escolha **Modo** antes de importar os originais. O app guarda
a escolha para a próxima fila. Para comparar dois modos, importe o mesmo original
novamente depois de trocar o modo. O nome da versão aparece na biblioteca.

| Modo | Duração do sinal de teste | Atualizações do modelo |
| --- | ---: | ---: |
| Rápido | 54 s | 20.000 |
| Equilibrado | 96 s | 40.000 |
| Alta fidelidade | 190 s | 80.000 |

A duração do sinal é diferente do tempo real de conversão. O Rápido mantém o
treino da versão 0.5.0. O modo Alta fidelidade amplia o sinal e o treino,
com maior consumo de bateria. O ganho de qualidade depende da captura e do
sinal tocado. Os três modos usam os mesmos nove segundos finais para medir
o resultado e exigem os mesmos limites de qualidade. O formato e a carga
declarada na G1X continuam iguais.

Versões de treino diferentes coexistem na biblioteca. A atualização reconhece
conversões da 0.5.0 como Rápido. Os modelos Compact já compatíveis são
importados diretamente, sem treino, uma única vez entre os modos.

## Originais Zoom

1. Atualize o aplicativo sem desinstalar a versão anterior. Conecte a G1X FOUR
   2.00 por OTG, feche outros apps MIDI e abra **Efeitos → Originais Zoom →
   Ler originais da Zoom**. Confira espaço, instalados e disponíveis.
2. **Mapear uso nos patches** consulta as 50 memórias e identifica os efeitos
   usados, mesmo desligados. **Mostrar instalados sem uso** filtra os candidatos
   a remoção. O mapa é opcional. O app repete a verificação antes de remover.
   Alterações ainda não salvas no patch ativo ficam fora desse mapa.
3. Busque por nome, arquivo ou categoria. Marque cada efeito que deseja
   instalar ou remover. A marca significa uma alteração pendente. O resumo
   mostra cada operação e estima o espaço restante em páginas de 4.090 bytes.
   O espaço inicial precisa cobrir as adições mais 16.360 bytes de margem.
   Se faltar espaço, faça as remoções em um lote separado.
4. **Baixar da Zoom** transfere os originais selecionados para o tablet.
   O app verifica o nome no ZIP, tamanho, SHA-256, CRC, identificador e versão.
   A instalação pode usar a cópia privada já verificada sem conexão de rede.
   Se um pacote mudar no servidor ou estiver indisponível, a instalação com
   esse download fica bloqueada.
5. Para o primeiro teste, marque **um efeito disponível**. Depois do download,
   toque em **Testar sem gravar**. A simulação via USB confere o catálogo,
   a presença dos arquivos e as cópias locais. Para remoções, confere também
   o uso e copia os efeitos para o tablet. Essa etapa só lê a pedaleira.
6. Para gravar, selecione na pedaleira um patch salvo sem nenhum dos efeitos
   a remover. Desative AUTO SAVE e silencie a saída. Toque em **Revisar alterações**.
   Confira a lista e confirme com `INSTALAR` ou, se houver remoção, `APLICAR`.
   Não troque de patch. Mantenha o app aberto, a alimentação e o USB conectados.
   **Uma interrupção ao gravar o catálogo pode impedir a inicialização, sem
   recuperação garantida.** Se ocorrer erro depois de começar a gravar,
   mantenha a conexão e alimentação, não repita o procedimento, copie o
   relatório e exporte a cópia em **Zoom e IR**.

O app mantém a entrada de cada original no catálogo. Altera o indicador de
instalação e, apenas no caso de SuperCho ausente com referência 1.40, oferece
explicitamente a versão 1.50 da Zoom. Outras versões divergentes ficam
protegidas. Nenhum módulo NAM ou IR é alvo deste painel. O app relê os novos
arquivos e o catálogo antes de excluir arquivos desmarcados no índice.
A cópia privada permanece disponível para reinstalação. Limpar os dados ou
desinstalar o aplicativo apaga as cópias. O ZIP exportado é para preservação.

A lista vem do [catálogo da Zoom](https://www.zoom.co.jp/archive/ZDLM/AllZDL3.lst),
modelo G1X FOUR, 148 efeitos distintos. O APK inclui os metadados de identificação
e verificação. Os arquivos de efeitos originais são obtidos individualmente da
Zoom. Este projeto é independente e não tem vínculo com a Zoom.

## NAM e IR personalizados

1. Mantenha o VXTB3 instalado. Em **Efeitos → NAM e IR**, toque em **Ler efeitos da Zoom**.
   A consulta confere o catálogo e identifica os módulos pelo nome, ID,
   versão e conteúdo. O painel mostra a memória disponível e as posições
   personalizadas. Os efeitos de fábrica e o VXTB3 ficam protegidos.
2. Em **Instalar da biblioteca**, selecione capturas. Para instalar um gabinete
   em posição livre, escolha um WAV para IR Lite ou IR CAB. O IR Lite pode
   ser preparado diretamente de um WAV compatível com o conversor de IR CAB.
   **Remover da Zoom** seleciona módulos a excluir fisicamente da pedaleira.
   A seleção por si só não grava nada.
3. Se marcou uma remoção, **Conferir uso nos patches** consulta as 50 memórias
   sem gravar. Antes de remover, o app repete a verificação. Uma referência
   no cabeçalho ou na tabela de efeitos, inclusive em bypass, bloqueia o lote.
   Um erro de resposta, endereço, estrutura ou CRC também bloqueia a remoção.
   O app não modifica nem guarda patches. A consulta não cobre edições ainda
   não salvas. Deixe um patch de fábrica selecionado com AUTO SAVE desativado.
4. Confira a lista e a estimativa de memória. A gravação precisa de espaço
   para todos os módulos novos e de 16.360 bytes de margem antes de liberar
   arquivos antigos. Para reutilizar uma posição, conclua a remoção primeiro.
   Use **Limpar seleção** para descartar o lote antes de confirmar.
5. **Revisar alterações** mostra cada operação. A instalação é experimental.
   Uma falha durante a substituição do catálogo pode impedir a inicialização,
   sem garantia de recuperação. Se aceitar o risco, confirme com
   `INSTALAR` para adições ou `APLICAR` para lotes com remoção. Mantenha o
   tablet e a pedaleira alimentados, o app aberto e o USB conectado.
6. O app guarda os arquivos afetados e os índices anterior e previsto. Grava e
   relê os módulos novos, atualiza o catálogo do lote e verifica o resultado
   antes de apagar os módulos retirados. Uma operação interrompida pode
   deixar arquivos sem registro. Se houver falha após iniciar a gravação,
   mantenha a alimentação e o USB, não reinicie nem repita a operação.
   Copie o relatório e exporte a cópia em **Zoom e IR**.
7. Depois de uma remoção bem-sucedida, **Reinstalar de uma cópia** lista
   arquivos verificados no armazenamento privado do app, quando a posição
   original está livre. A opção não restaura uma pedaleira que não inicializa.
   O ZIP exportado serve para preservar os arquivos. O app não importa ZIPs.
   Desinstalar o app ou limpar os dados apaga a biblioteca e as cópias internas.

## Importar e instalar

1. Atualize o APK sobre a versão anterior sem desinstalar. Para converter,
   a pedaleira pode ficar desconectada. Deixe o tablet com carga suficiente.
2. Em **Capturas**, toque em **Importar .nam** e escolha até oito originais.
   Cada arquivo pode ter até 8 MiB. A conversão é automática e um arquivo já
   preparado volta da biblioteca. A fila processa um arquivo por vez e pode
   demorar vários minutos. **Cancelar fila** preserva os resultados concluídos.
3. Selecione uma captura pronta. Confira o nome, a taxa de origem e o resultado.
   **Renomear** altera o rótulo de até cinco caracteres no tablet. **Exportar .nam**
   salva uma cópia Compact com dois ou três canais. Ambas as etapas são opcionais.
   **Retirar da biblioteca** apaga só a cópia local. O original fica intacto.
4. Para instalar, use a G1X FOUR 2.00 com o VXTB3 da primeira instalação e
   ao menos 36.810 bytes livres para 659 pesos ou 32.720 para 328 pesos. Selecione um patch de fábrica, desligue AUTO SAVE
   e silencie a saída. Use alimentação estável e OTG com cabo de dados.
   **Consultar pedaleira** faz uma leitura e volta à captura selecionada.
5. **Revisar instalação** mostra a categoria e a posição. É uma gravação experimental.
   Um erro de escrita no catálogo ou módulo incompatível pode impedir a
   inicialização, sem recuperação garantida. Só se aceitar o risco, digite
   `INSTALAR NAM` e toque em **Instalar**. Mantenha a alimentação, o app
   aberto em primeiro plano e o USB conectado.
6. Aguarde **NAM INSTALADO**. Se a gravação falhar, não repita nem reinicie.
   Mantenha a conexão e a alimentação, copie o relatório e exporte a cópia.
7. Para o primeiro teste, selecione o novo NAM sozinho em outro patch com
   volume baixo e os quatro outros slots vazios. Preserve o patch do VXTB3.
   Confira a categoria, o áudio, o bypass e os controles antes de salvar.

O app usa a primeira posição livre da categoria. Os modelos de 659 pesos usam o
código do VXTB3 instalado e verificado pelo SHA-256. DRIVE 328 usa um módulo
próprio com pesos zerados no APK. O app confere seu SHA-256 antes do uso. O app rejeita pesos duplicados
entre categorias, protege o arquivo de destino contra sobrescrita, salva o
índice anterior e o previsto e relê os arquivos. A instalação não edita patches.

## Conversão e limites

* DRIVE 328 usa 2 canais internos e 14 camadas. Para converter, use o .nam.
  Um Compact exportado de 328 pesos pode ser reimportado diretamente.
* Um Compact de 3 canais, 14 camadas, 659 pesos e 44,1 kHz entra diretamente.
  Um N2ZBANK.ZD2 Compact de um modelo do nam2zoom v1.2.3 também serve.
  Nesse caso o importador aproveita só os pesos e o nome após validar o banco.
* Outros originais compatíveis a 44,1 ou 48 kHz passam pelo
  [NAM Core fixado pelo projeto](https://github.com/sdatkinson/NeuralAmpModelerCore/tree/0b3d3c97b0859a3a8c92a8628c4dd89a25eb5842).
  O leitor aceita configurações mono de WaveNet, SlimmableContainer, LSTM,
  Linear e Sequential. Valida dimensões, pesos e memória antes de carregar.
  Há limites de tamanho e profundidade. Redes com DSP condicional, grupos
  de convolução não unitários e FiLM ativo estão fora desse perfil.
* Para SlimmableContainer, o motor usa o modelo de faixa completa (1,0).
  O app usa um sinal sintético local, reamostragem polifásica
  e um otimizador Adam com três threads. O treino usa perda quadrática
  ponderada e redução cossenoidal da taxa de aprendizado. O desktop usa outro
  sinal, outra perda e outro otimizador de taxa. Os pesos podem diferir.
* A estrutura Compact segue `training/a2-mid-44100/model.json`. O aplicativo
  usa `compact_pair.c` ou `drive_pair.c` para avaliar os últimos nove segundos,
  separados do treino e da escolha dos pesos. Segue os critérios de
  `tools/nam2zoom/adapt.py` com ESR de até 5% e correlação mínima de 0,95.
  ESR é a energia do erro dividida pela energia da referência. A conversão
  fica bloqueada se falhar. O teste sintético não mede fidelidade perceptiva
  e não garante compatibilidade física. Arquivos Compact diretos não passam
  por nova destilação e não recebem uma pontuação de fidelidade.
* O app não incorpora o IR durante a conversão. Prefira capturas sem gabinete
  para usar o IR Lite como bloco independente.

## Verificação física e versões

A consulta USB funcionou com o Galaxy Tab S9 FE e Android 16 na versão 0.1.0.
O Android 0.2.1 instalou IR CAB. Mesmo com três slots vazios, a combinação
VXTB3 → IR CAB mostrou PROCESS OVERFLOW. Na versão 0.3.0, **VXTB3 → IR Lite**
funcionou sem sobrecarga. A reinicialização foi confirmada com o VXTB3 sozinho.
A conversão 0.5.0 foi confirmada no tablet. Os três modos da versão 0.6.0
passaram por testes em Linux via JVM e JNI. A versão 0.9.0 ainda aguarda
teste físico no tablet, inclusive a leitura dos patches e as gravações do gerenciador.

## IR Lite com o VXTB3 e o IR CAB já instalados

1. Descarte as alterações do patch em sobrecarga, selecione um patch original,
   desligue AUTO SAVE e silencie o amplificador. Mantenha a alimentação estável.
2. Em **Zoom e IR**, toque em **Consultar pedaleira**. O app lê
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
2. Abra **Zoom e IR**. Feche outros apps MIDI e alimente a Zoom de forma estável. Deixe apenas uma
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
Esse procedimento é só para a primeira instalação do IR CAB. Para remoção, use **Efeitos**.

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

A permissão de internet atende ao botão **Baixar da Zoom**. O servidor
`www.zoom.co.jp` recebe o pedido do ZIP do efeito e o endereço IP da conexão.
O app não envia capturas, IRs, patches ou o catálogo da pedaleira. Não solicita
permissão de leitura geral do armazenamento. A escolha
de um arquivo usa o seletor do Android. O relatório copiável lista o modelo
do tablet, a versão do Android, identificadores de produto e interfaces USB,
totais, estado da leitura e hashes. O aplicativo não lê números de série.
O APK inclui moldes de gabinete zerados e o motor de conversão. Nenhuma
captura ou IR pessoal é distribuído. O app usa um serviço em primeiro plano
e pode manter a CPU ativa durante o treino. A biblioteca em armazenamento
privado guarda os pesos, o nome, os hashes e os resultados. Os arquivos de
exportação e as cópias de instalação podem conter dados pessoais.

## Compilação e testes

O módulo sem capturas fica em `release/g1x-drive328.bin`. Consulte a
[reprodução do ensaio](../../docs/G1X-FOUR.md#dois-nam-em-série).
Para testar a conversão local, compile a biblioteca JNI em uma pasta de
trabalho nova e use um arquivo pessoal. Defina WORK, ANDROID_JSON e NAM_CORE.
Escolha um diretório de objetos para o compilador do host.

```sh
NF_OBJECTS="$WORK/obj" bash native/build_native.sh "$WORK" host
javac -encoding UTF-8 -cp "$ANDROID_JSON" -d "$WORK" src/{Four,Cab,Nam,Library,ImportNam,Converter}.java tests/Drive328Test.java
java -Xcheck:jni -Djava.library.path="$WORK" -cp "$WORK:$ANDROID_JSON" io.github.fredericxs.neuralfour.Drive328Test "$WORK/result" /local/drive.nam BALANCED
```

O teste salva cópias privadas em result. Para simular as transferências com
328 pesos, use o comando de drive.py abaixo e adicione `"$WORK/result/out.nam"`
como quinto argumento. O terceiro argumento continua sendo o Compact de 659 pesos.


Para o ensaio de AMP e DRIVE sem USB, com o SDK e as dependências descritos
abaixo, rode a partir da pasta do app

```sh
python tests/drive.py /local/FLST_SEQ.ZT2 /local/N2ZBANK.ZD2 /local/out.nam /local/android-json.jar
```

Use um índice original sem NAM, o módulo VXTB3 já adaptado de 18.560 bytes
e um Compact diferente. O ensaio verifica metadados, biblioteca antiga,
exportação e 12 cenários MIDI. Inclui ocupação das oito posições, alterações
mistas, destino ocupado, falta de memória, módulo alterado, uso em patch
com bypass, duplicidade, remoção e restauração. Os arquivos ficam locais.


Primeiro gere o molde com o comando de compilação do IR Lite descrito acima. O arquivo gerado fica fora do Git. O script `release/empty_cab_templates.py` prepara os dois moldes vazios para o APK.

Use Linux x86-64, Python 3, Git, JDK 21, Android SDK Platform 35, Build Tools
35.0.0, NDK r27c e zip. Defina ANDROID_NDK_HOME para o NDK. O script
`native/get_core.sh` obtém NAM Core e Eigen nas revisões fixadas. NAM_CORE
pode apontar para uma cópia local nessas revisões. NF_OBJECTS pode apontar
para um cache persistente de objetos, separado por compilador.
A partir desta pasta,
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
da versão 0.9.0 é a mesma usada em 0.7.0 e 0.8.0.

Para conferir as referências públicas sem USB, use
`python tests/stock_catalog.py | diff - stock.tsv`. O script aceita como argumento
opcional uma pasta local com AllZDL3.lst e os ZIPs. Revise divergências antes
de atualizar a lista. Com o SDK configurado, rode
`python tests/stock.py /caminho/FLST_SEQ.ZT2 /pasta/dos/zips`. O teste confere
os 148 pacotes, rejeita 148 arquivos modificados e simula 20 cenários de
gerenciamento, incluindo uso nos patches, cópia, reinstalação offline, falta de
espaço, catálogo desatualizado e interrupção de gravação.

Para o teste do importador JVM, rode `python tests/imports.py /caminho/android-json.jar`
com o org.json compatível com Android (por exemplo, com.vaadin.external.google
android-json 0.0.20131108.vaadin1). O app usa o org.json nativo do sistema.
A simulação com o plano privado cobre 62 casos de transferência e 15 casos do gerenciador. O segundo
argumento opcional de trial.py aceita 659 pesos float32 little-endian para
testar uma captura alternativa. Nenhuma simulação grava na pedaleira.

Para o teste integrado de conversão em Linux, instale g++, defina ANDROID_JSON
para esse JAR, use uma pasta de saída nova e reserve a pasta para dados privados.
O primeiro teste usa um original que precisa de treino. O segundo cobre o
atalho de importação do Compact exportado.

```sh
export NF_OBJECTS=/tmp/nf-host
bash tests/workspace.sh /tmp/nf-original /caminho/modelo.nam
bash tests/workspace.sh /tmp/nf-equilibrado /caminho/modelo.nam original BALANCED
bash tests/workspace.sh /tmp/nf-alta /caminho/modelo.nam original HIGH
javac -encoding UTF-8 -cp "/tmp/nf-original:$ANDROID_JSON" -d /tmp/nf-original tests/ProfilesTest.java
java -cp "/tmp/nf-original:$ANDROID_JSON" io.github.fredericxs.neuralfour.ProfilesTest
bash tests/workspace.sh /tmp/nf-compact /tmp/nf-original/out.nam direct
python3 native/teacher_test.py "$NF_OBJECTS" "${NAM_CORE:-$NF_OBJECTS/core}"
```
