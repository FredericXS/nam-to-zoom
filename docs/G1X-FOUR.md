# G1X FOUR 2.00 · desenvolvimento experimental

Base MIT nam2zoom v1.2.3, commit 5bb02a20. Mantenha os créditos e as licenças
dos componentes de terceiros. A identificação MIDI foi confirmada em uma G1X FOUR no Windows com a
versão portátil original. O leitor executado pelo PowerShell também obteve duas leituras iguais
do catálogo real. O áudio foi testado no computador. Em uma G1X FOUR 2.00, o teste USB gravou, releu e
removeu 12.000 bytes temporários. O índice permaneceu idêntico e o espaço
livre voltou ao valor inicial. O usuário confirmou que o NAM VXTB3
funcionou na G1X FOUR 2.00, com áudio e controles, inclusive após desligar e
religar. Esse resultado vale para o módulo específico do teste.

## Biblioteca e conversão no Android

O [Neural Four 0.9.0](../apps/neural-four-android/README.md) prepara originais
no tablet em três modos e valida o Compact. O gerenciador instala e remove
AMPs, drives e IRs personalizados, preservando o VXTB3. A seção separada
**Originais Zoom** gerencia os efeitos nativos da G1X FOUR. Consulte o
[procedimento e os limites](../apps/neural-four-android/README.md#originais-zoom)
antes de alterar o catálogo. A validação dessa seção ainda é de simulador.
O procedimento abaixo continua restrito ao primeiro NAM no Windows.

## Dois NAM em série

### DRIVE 328 na versão 0.9.0

O DRIVE 328 usa a arquitetura Compact de dois canais internos com 14 camadas.
São 2 pesos de entrada, 22 por camada e 18 na saída, totalizando 328.
O treino e a retropropagação usam essa largura desde o início. A execução
usa `drive_pair.c` tanto no teste da conversão quanto no callback C674x.
A versão de 659 pesos continua nas categorias AMP e DRIVE.

| Recurso | DRIVE 659 | DRIVE 328 | DRIVE 328 + AMP 659 |
| --- | ---: | ---: | ---: |
| Carga declarada no INFO | 150 | 90 | 240 |
| Arquivo ZD2 em bytes | 18.560 | 13.485 | 32.045 |
| Flash em páginas de 4.090 bytes | 20.450 | 16.360 | 36.810 |
| Histórico em RAM, bytes | 20.076 | 13.384 | 33.460 |
| Código .text em bytes | 10.880 | 7.200 | 18.080 |
| Produtos lineares por amostra | 574 | 271 | 845 |

O DRIVE 328 ocupa L1 a L4 no grupo 03, com IDs de 0x03002187 até 0x03002487,
em passos de 0x100. O APK inclui um módulo sem pesos pessoais gerado com
TI CGT 8.3.1 e o scaffold do StompHacks. O SHA-256 fixa esse módulo.
A montagem local altera o ID, os dois nomes, os pesos e o CRC. O arquivo
original do VXTB3 permanece intacto.

**Estimativa de carga.** A proporção de produtos lineares dá aproximadamente
71 unidades a partir das 150 do AMP. Reservei 90 para o experimento, incluindo
margem para o custo fixo. Uma verificação independente dos arquivos assembly
contou cerca de 877 pacotes de execução no laço residual do DRIVE 328 contra
3.290 no AMP por par de amostras. O compilador escalonou as 14 camadas com
intervalo de 58 ciclos no laço principal do DRIVE. A contagem exclui a saída,
os controles, acessos com espera, cache e firmware. Esses cálculos não medem
o consumo real nem demonstram que a G1X aceita a soma de 240.

**Testes locais.** Em 131.072 amostras por ensaio a cascata DRIVE 328 → VXTB3
reproduziu bit a bit duas passagens separadas, com sentinelas de memória e
trocas de bypass. O núcleo de dois canais foi comparado à implementação
escalar independente. O erro absoluto máximo foi menor que 0,000001 nos dois
casos testados. No simulador, 12 cenários de transferência foram exercitados
com cada tamanho de modelo. O tablet, o DSP real e um overdrive físico ainda
precisam de validação.

| Entrada de teste | Modo | ESR | Correlação | Resultado |
| --- | --- | ---: | ---: | --- |
| Saturação sintética LSTM | Rápido | 0,034% | 0,9998 | Aprovada |
| Captura de amplificador a 48 kHz | Rápido | 5,25% | 0,9736 | Bloqueada |
| Mesma captura | Equilibrado | 4,30% | 0,9784 | Aprovada |

A fonte sintética é uma LSTM de uma camada e uma unidade com saturação.
A captura de amplificador testa um modelo mais complexo. Os resultados
não caracterizam a fidelidade para uma captura real de overdrive.

**Reprodução local.** Use um diretório de saída novo, o SDK apontado por
NAM2ZOOM_STOMPHACKS, o compilador TI e as dependências do projeto.
AMP_BUILD é o diretório de compilação do VXTB3. O teste de áudio requer
um DRIVE convertido e os pesos do AMP em float32 little-endian.

```sh
python tools/build_g1x_drive328.py "$OUT" --ti "$G1X_TI_CGT"
cmp "$OUT/drive328.bin" release/g1x-drive328.bin
python tests/drive328_schedule.py "$AMP_BUILD/amp.asm" "$OUT/build/drive.asm"
python tests/dual_nam.py "$AMP_BUILD" /local/drive328.bin /local/amp.f32
```

O último comando recebe 1.312 bytes de pesos no segundo argumento.
O módulo vazio gerado para o APK contém 13.485 bytes e não deve ser instalado diretamente.

### Referência anterior de dois modelos de 659 pesos

**Conclusão para a versão 0.8.0** — AMP e DRIVE podem coexistir no catálogo
simulado. O uso simultâneo no mesmo patch tem alto risco de PROCESS OVERFLOW.
A G1X FOUR 2.00 ainda precisa validar a nova categoria e o carregamento do par.

O gerenciador mantém N2 a N5 em AMP (04, IDs 0x04001987 a 0x04001C87) e
aloca D1 a D4 em DRIVE (03, IDs 0x03001D87 a 0x03002087), em passos de 0x100.
O grupo, o identificador interno, o registro ZT2 e os campos DRIVE e DRV/DRIVE
do ZD2 seguem a categoria escolhida. O teste compara código e dados fixos
com o VXTB3. O motor Compact e a carga INFO permanecem iguais. Trocar a
categoria de um modelo de amplificador não muda seu timbre para overdrive.

| Recurso | Um NAM | Dois NAM |
| --- | ---: | ---: |
| Carga declarada no INFO | 150 | 300 |
| Arquivos ZD2 | 18.560 B | 37.120 B |
| Flash em páginas de 4.090 B | 20.450 B | 40.900 B |
| Histórico das redes em RAM | 20.076 B | 40.152 B |
| Chamadas do núcleo de duas amostras por bloco | 8 | 16 |

A carga de 300 supera a soma de 270 que já gerou PROCESS OVERFLOW no
teste físico anterior com o VXTB3 e o gabinete longo, sem outros efeitos.
O limite de 270 documentado no SDK é de outro modelo. O valor exato da G1X
e os ciclos disponíveis permanecem desconhecidos. Há cerca de 362,8 µs para
o bloco completo de 16 amostras a 44,1 kHz, incluindo firmware e outros custos.
A memória livre para arquivos não informa a capacidade de processamento.
Reduzir o número no INFO sem reduzir o trabalho real poderia causar falhas.

### Ensaio de áudio em computador

O teste compila duas cópias do callback de áudio com pesos diferentes e
memórias independentes. Compara o processamento de todo o sinal em duas
passagens com a execução em série a cada bloco. Inclui aquecimento,
mudanças de bypass, sentinelas e sinal de teste com variação de nível.
Na execução local com duas capturas de amplificador disponíveis, as 131.072
amostras em 8.192 blocos foram idênticas entre as duas execuções, sem falha
das sentinelas. O resultado verifica a independência dos estados no host.
Não mede ciclos do DSP, comportamento do carregador ou timbre de um pedal real.

Para reproduzir na raiz do projeto em Linux, use a pasta que contém
`sh_params.h` do AMP G1X e dois conjuntos privados de 659 float32 little-endian.

```sh
python tests/dual_nam.py /local/amp/build /local/drive.f32 /local/amp.f32
```

### Cálculo de produtos lineares

A versão 0.9.0 permite treinar apenas o DRIVE com dois canais internos e preservar o
AMP de três canais. Com as mesmas 14 camadas, o número de multiplicações
lineares por amostra do núcleo é `C + 14 × (4C² + C) + 8C + 1`, contando a
projeção, convoluções, condicionamento, resíduos, saída e escala. Isso exclui
ativações, controles, endereçamento e movimentação de dados. Com três canais
são 574, com dois seriam 271. O par passa de 1.148 para 845, queda teórica
de 26,4% nesses produtos. A estimativa não se converte diretamente em carga
INFO. A variante de 328 pesos ainda exige validação física.

## Teste restrito de um NAM

**Risco de falha de inicialização sem recuperação garantida.** A gravação do índice
substitui o arquivo anterior e pode ficar incompleta se houver uma interrupção.
O utilitário não altera patches, firmware ou arquivos de gabinete.

O [G1X-NAM.pyz](../release/G1X-NAM.pyz) requer a pasta portátil original
v1.2.3. Em modo padrão, o comando abaixo só valida os arquivos locais.
Use o caminho do plano salvo pelo G1X-Preparar em `$plano`.

```powershell
.\runtime\python\python.exe -B .\G1X-NAM.pyz --plan $plano
```

O pacote contém um molde sintético. O programa lê só os pesos e o nome
do modelo para preencher esse molde. Rejeita qualquer resultado diferente
do único SHA-256 aprovado. Recalcula o índice a partir do original e exige
igualdade com a simulação guardada. Não aceita um arquivo ZD2 avulso.

A opção explícita `--install` inicia a transferência sem nova pergunta.
Use apenas no teste autorizado, com volume baixo, energia estável, suspensão
desabilitada e apenas uma G1X FOUR 2.00 conectada em modo normal. Feche
Guitar Lab, nam2zoom e outros programas MIDI. Não feche a janela durante a
operação. O instalador lê duas vezes o índice atual e recusa alterações
desde a preparação. Guarda o índice e o resultado previsto em uma pasta
local nova. A cópia é privada e não garante recuperação. Só registra o NAM
depois da leitura de retorno integral do módulo. O mecanismo verifica o
índice antes e depois de substituí-lo. A mensagem `INSTALADO` confirma os
arquivos lidos de volta. Confira o áudio separadamente.

Em caso de interrupção, mantenha alimentação e USB, não reinicie a pedaleira
e não execute outra gravação. Guarde a saída inteira. A opção separada
`--remove` serve apenas para uma remoção deliberada com o mesmo plano, sem
patches dependentes e com a conexão funcionando. Exige que o índice atual e
o módulo correspondam exatamente à instalação. Não serve para reparar um
índice truncado. Uma falha pode deixar um arquivo sem registro.

Os testes em `tests/test_g1x_nam.py` usam um transporte simulado. Para
recriar o pacote a partir do molde, use `python release/build_g1x_nam.py`.

## Gabinete IR após o VXTB3

O [G1X-IR.pyz](../release/G1X-IR.pyz) prepara um efeito independente
`CABINET → IR CAB` a partir de um WAV de gabinete no Windows. O instalador Android 0.2.1 gravou
o IR CAB de 1.536 amostras, que apareceu na categoria CABINET. A G1X FOUR
recusou o par VXTB3 e IR CAB com PROCESS OVERFLOW. O IR Lite de 512 amostras funcionou
com o VXTB3. Consulte o [guia para Android](../apps/neural-four-android/README.md). Há risco de
travamento ou falha de inicialização sem recuperação garantida.

Use a pasta portátil original v1.2.3 e o mesmo plano usado para instalar
o VXTB3. Preserve toda a pasta G1X-read correspondente. Com o caminho
do plano em `$plano`, o comando a seguir faz apenas a conversão e verificação
local. Arraste o WAV quando solicitado. O arquivo permanece no computador.

```powershell
.\runtime\python\python.exe -B .\G1X-IR.pyz --plan $plano
```

Use um IR mono em WAV ou WAVEX, até 10 MiB e 500 ms, a 44,1, 48, 88,2
ou 96 kHz. O programa converte para 44,1 kHz, remove até 10 ms de silêncio
inicial e limita o filtro a 1.536 amostras (34,83 ms). Informa a energia da
cauda descartada e interrompe acima de 1%. A opção explícita `--trim`
aceita essa perda e suaviza as últimas 64 amostras nesse caso. O programa
atenua o IR se o pico de resposta em frequência exceder ganho unitário.
O ajuste em dB aparece no terminal. O WAV original fica intacto.

Para iniciar o teste, feche o Guitar Lab e o nam2zoom. Use uma única
G1X FOUR 2.00 em modo normal, alimentação estável e suspensão desativada.
Selecione um patch de fábrica, desligue AUTO SAVE e silencie o amplificador.

```powershell
.\runtime\python\python.exe -B .\G1X-IR.pyz --plan $plano --install
```

O programa pede autorização local com `INSTALAR IR` antes de abrir o MIDI.
Enter cancela. A sessão verifica identidade, catálogo pós-NAM, SHA-256 do
VXTB3, ausência do gabinete e pelo menos 28.630 bytes livres. Só permite
escrita do gabinete e do índice. Preserva no computador o índice anterior,
o previsto e o gabinete gerado numa subpasta G1X-IR do plano. A gravação
do índice começa depois da leitura de volta do IR. A mensagem
`IR INSTALADO | VXTB3 intacto` confirma a releitura dos arquivos.
Se a comunicação falhar, mantenha USB e alimentação, preserve a saída
completa e não reinicie nem repita o comando.

Com o IR Lite instalado, teste apenas AMP → NAM VXTB3 seguido de CABINET → IR Lite.
Deixe os outros slots vazios. Comece com volume externo baixo e Level
abaixo de 50. Alterne o bypass do gabinete com o NAM ligado. Level 50
preserva o ganho do filtro preparado. Não salve o patch no primeiro teste.
Em caso de PROCESS OVERFLOW, travamento ou ruído anormal, silencie a saída
e interrompa o teste.

Para retirar deliberadamente o gabinete com a pedaleira funcionando,
elimine primeiro as referências ao IR nos patches salvos. Use o mesmo
plano e forneça em `$copiaIR` o caminho de N2ZCAB.ZD2 salvo na instalação.

```powershell
.\runtime\python\python.exe -B .\G1X-IR.pyz --plan $plano --remove $copiaIR
```

A remoção exige a frase `REMOVER IR`, o mesmo índice, o mesmo IR e o
VXTB3 intacto. Restaura o índice pós-NAM antes de apagar o IR. Não serve
para recuperar uma instalação interrompida. Remova o IR antes de remover
o NAM pelo utilitário anterior.

O pacote é gerado por `python release/build_g1x_ir.py`. Os testes em
`tests/test_g1x_ir.py` usam o simulador mock_pedal do SDK de desenvolvimento.
Os moldes distribuídos usam dados sintéticos.

## Ensaio offline com dois ZD2

O [G1X-Offline.pyz](../release/G1X-Offline.pyz) gera dois módulos experimentais
no computador a partir do `plano-g1x.zip` já salvo. A pedaleira pode ficar
desconectada. Coloque o utilitário ao lado de `nam2zoom.exe` da distribuição
portátil v1.2.3. Com o caminho do plano na variável `$plano`, execute no PowerShell

```powershell
.\runtime\python\python.exe -B .\G1X-Offline.pyz --plan $plano
```

O resultado fica em uma nova subpasta `G1X-offline-*` ao lado do plano.
O arquivo privado `ensaio-offline.zip` inclui o relatório `validation.json`,
`N2ZBANK.ZD2` com uma captura Compact e `N2ZCAB.ZD2` com um IR de teste
sintético. Para usar um IR próprio, acrescente `--ir "C:\Audio\cab.wav"`.
A versão portátil aceita WAV mono PCM de 16 bits a 44.100 Hz com 1 a 1.536
amostras. Completa o final com zeros e preserva a duração do processamento.
O controle Level do gabinete varia de 0 a 100 e inicia em 50, com ganho unitário.

O utilitário confere o banco e o catálogo guardados no plano. Simula a inclusão
dos dois módulos e a restauração em memória. O arquivo original e a lista da
pedaleira ficam intactos. O relatório usa o espaço livre registrado no plano.
O teste não verifica mudanças posteriores na pedaleira.

**Não instale os ZD2 avulsos deste ensaio.** Os utilitários de teste
reconstroem os módulos a partir de moldes fixos e conferem o índice atual.

### Interface e recursos

O empacotador gera código C674x e tabelas de parâmetros pelo StompHacks.
Aplica o destino FOUR, as categorias AMP e CABINET, o cabeçalho INFO, os
ícones BMP e os desenhos internos para a tela da pedaleira. O bloco AMP
usa uma imagem externa de 47 × 30 e uma interna de 23 × 30. O gabinete
usa 24 × 30. A área interna do gabinete ocupa quatro faixas de oito pixels,
com os dois últimos pixels em branco. As rotinas usam 16 amostras por canal,
áreas de estado separadas e históricos distintos. O formato do descritor de
memória e o espaço concedido a cada instância precisam de validação física.

| Recurso em bytes | NAM Compact | IR de 1.536 amostras |
| --- | ---: | ---: |
| Arquivo experimental de referência | 18.560 | 11.479 |
| Código | 10.880 | 1.920 |
| Constantes | 3.454 | 6.776 |
| Histórico | 20.076 | 6.144 |
| Estado com sentinela | 132 | 132 |
| Coeficientes de controle | 64 | 64 |
| Quadro local da rotina de áudio segundo o compilador | 224 | 0 |

As duas alocações de arquivo consomem oito páginas de 4.090 bytes úteis.
Com mais quatro páginas para o índice e a margem, o cálculo exige 49.080
bytes livres. Os 26.220 bytes de histórico são RAM adicional. Não existe
uma medição de quanta RAM a G1X concede a esses blocos simultaneamente.

O prazo de processamento do par é 362,812 microssegundos a cada 16 amostras
a 44,1 kHz, incluindo o trabalho do firmware. O FIR cheio requer 24.576
produtos por bloco. Os quatro acumuladores permitem ao TI CGT 8.3.1
iniciar um grupo de quatro produtos a cada quatro ciclos no laço principal.
Esse intervalo exclui inicialização, finais de laço, transições, cache e
o NAM. O par original declara 150 + 120. A referência de 270 do SDK
é do MS-70CDR+. O orçamento exato da G1X FOUR e o tempo real no DSP
continuam desconhecidos.

### Compilar o par a partir dos fontes

Use o ambiente completo do StompHacks descrito no guia de desenvolvimento,
com a pasta `.venv` configurada, o compilador TI 8.3.1 e as dependências de
áudio, Pillow, crcmod, construct e pyelftools. O exemplo abaixo usa arquivos
locais e o espaço fornecido na variável `$livre`, em bytes.

```powershell
python tools/build_g1x_pair.py $banco $ir --ti 'C:\ti\ti-cgt-c6000_8.3.1' --catalogue $indice --free $livre --output .\ensaio-local
```

O diretório privado `offline` contém os arquivos finais. Os diretórios
`amp/build` e `cab/build` contêm apenas intermediários do SDK. O comando
`python release/build_g1x_pair.py` recompila o utilitário portátil com um
banco sintético e um IR de teste gerado por código. A distribuição não
inclui capturas pessoais, índices de usuário ou o compilador da TI.

## Preparar um NAM sem gravar na pedaleira

Com o Guitar Lab e o nam2zoom fechados, conecte apenas uma G1X FOUR 2.00
em modo normal. Salve [G1X-Preparar.pyz](../release/G1X-Preparar.pyz) ao
lado de `nam2zoom.exe` no pacote portátil v1.2.3. Abra o PowerShell nessa pasta.

```powershell
.\runtime\python\python.exe -B .\G1X-Preparar.pyz
```

Arraste o `N2ZBANK.ZD2` original para a janela e pressione Enter.
O arquivo `N2ZBANK.ZIC` deve estar na mesma pasta do banco. Use
`--label NOME` para exigir a etiqueta exata do modelo antes de abrir MIDI.

O comando identifica a G1X, consulta o espaço e lê duas vezes o índice
atual na mesma conexão. Fecha as portas MIDI antes de simular a inclusão
e a remoção do banco no computador. Os únicos comandos USB permitidos
são identificação, entrada e saída do modo PC, consulta de espaço e leitura
do índice. Nenhum patch é acessado e não há uma opção para instalar.

O programa cria uma pasta local `G1X-read-*`. Ela contém uma cópia do
índice atual, um relatório e, se houver espaço e o ensaio passar, o
arquivo `plano-g1x.zip`. O ZIP contém dados privados do banco e do catálogo.
Guarde-o localmente. Os dados de simulação servem para revisão e não devem
ser enviados à pedaleira. Uma reversão bem-sucedida em memória não garante
recuperação física. Gere um novo plano após qualquer alteração no Guitar Lab.

Para recriar o pacote com os fontes da branch, execute
`python release/build_g1x_prepare.py`. A lista de arquivos é explícita.
O utilitário USB de escrita temporária não faz parte do pacote.

## NAM com quatro controles

O protótipo em `dsp/g1x_four/amp.c` usa uma única captura Compact. A página
proposta contém quatro controles. Todos variam de 0 a 100 e iniciam em 50.

| Controle | Função |
| --- | --- |
| Input | Ajusta o nível antes do modelo. 50 preserva o nível mono. |
| Bass | Ajusta a faixa grave abaixo de aproximadamente 250 Hz. |
| Treb | Ajusta a faixa aguda acima de aproximadamente 2,5 kHz. |
| Vol | Ajusta o nível de saída. 50 corresponde ao ganho unitário. |

Os médios ficam neutros. Com o bloco ligado, a saída é totalmente processada.
O bypass conserva os canais esquerdo e direito. O gabinete continua em um
bloco FIR independente. O código do amplificador não consulta o seletor de
modelos nem chama a função de leitura do seletor do MS Plus.

O comando de desenvolvimento abaixo funciona a partir dos fontes do fork,
com as dependências de catálogo descritas na validação local. Usa o banco
original e o plano existente. Não precisa da pedaleira. Exemplo no PowerShell
com os caminhos locais dos arquivos em `$banco` e `$plano`.

```powershell
$env:PYTHONPATH = "tools"
python -m nam2zoom prepare-g1x-amp $banco --plan $plano --output .\amp-local
```

O comando confere o plano, copia os 659 pesos para `weights.f32` e gera
os fontes C e `amp-source.json` em uma pasta nova e privada. O uso de
`--plan` é opcional. O plano gerado pelo preparador anterior continua sendo
uma simulação do banco original. O novo código exige compilação própria
para o DSP, sem alteração desse plano ou do ZD2 de origem.

O teste `test_g1x_amp` exercita a chamada de áudio com um hospedeiro simulado
e os cabeçalhos gerados pelo StompHacks. Ele assume 16 amostras por canal,
44,1 kHz e uma região de 20.076 bytes para o histórico. Faltam confirmar
o acesso a essa memória, os endereços dos canais e os tempos de execução no
DSP da G1X FOUR. O espaço livre para arquivos não mede a RAM do DSP.

## Compilação para C674x

O comando de desenvolvimento abaixo gera dois objetos ELF de 32 bits em
uma pasta nova. Ele requer os fontes completos do StompHacks com as correções
do projeto, as dependências de validação local e o [TI C6000 CGT 8.3.1](https://www.ti.com/tool/download/C6000-CGT/8.3.1).
Passe a raiz que contém `bin` e `include` em `--ti`. No PowerShell, use
`$banco` para o caminho do banco Compact com uma captura e `$ir` para o WAV mono.

```powershell
python tools/build_g1x_objects.py $banco $ir --ti 'C:\ti\ti-cgt-c6000_8.3.1' --output .\objetos-locais
```

O teste de compilação usou Linux, CGT 8.3.1 e o alvo C6740 little-endian.
O script verifica o formato dos objetos, a presença da função de áudio
de cada bloco e a ausência de símbolos externos pendentes. O WAV é
convertido para 44,1 kHz no computador. Os coeficientes ficam em `cab.obj`.
Os pesos do modelo ficam em `amp.obj`. O gabinete recebe o sinal mono e
preserva os dois canais no bypass. Cada bloco requer uma instância própria.

| Objeto | Histórico de áudio exigido |
| --- | --- |
| `amp.obj` | 20.076 bytes |
| `cab.obj` | 4 bytes por coeficiente, até 6.144 bytes |

Essa tabela exclui código, constantes, pilha e estado de cada instância.
O limite de 1.536 coeficientes vem do leitor de WAV. A duração viável em
tempo real ainda depende de medições. O teste em computador exercita os
dois blocos em cadeia, inclusive com bypass independente e memória separada.
Faltam validar o contrato com o firmware, a alocação e o tempo por bloco.

A pasta gerada contém dados privados do modelo e do IR. O script não
produz arquivos ZD2, não usa MIDI e não altera o plano de instalação.
Os objetos ainda precisam da interface de cada efeito com o firmware.

## Espaço para um banco Compact

Para consultar o espaço no Windows, salve [g1x_space.py](../tools/g1x_space.py)
ao lado de `nam2zoom.exe` na versão portátil v1.2.3. Feche o Guitar Lab e o
nam2zoom e conecte uma G1X FOUR 2.00 em modo normal. No PowerShell dessa pasta,
execute o comando abaixo. Ele identifica a pedaleira, entra no modo PC, consulta
o espaço e sai do modo PC. Não abre arquivos da pedaleira.

```powershell
.\runtime\python\python.exe -B .\g1x_space.py
```

A prévia com um modelo e ícone BMP tem 18.698 bytes. O cálculo usa páginas
com 4.090 bytes úteis e a margem aplicada por `file_session.replace_flst`.

| Uso previsto | Páginas | Espaço reservado |
| --- | ---: | ---: |
| Banco com ícone embutido | 5 | 20.450 bytes |
| Índice de 8.502 bytes e margem de 4.096 bytes | 4 | 16.360 bytes |
| Total | 9 | 36.810 bytes |

Esse limite vale para o plano atual do fork. O firmware pode impor outros
requisitos. A mensagem `ESPACO OK` indica apenas capacidade de armazenamento.
Não comprova que o DSP executará o efeito. A instalação geral permanece desativada. O teste de um único módulo é experimental.

A simulação `rehearse-g1x` aceita `--free-bytes` com o valor da consulta.
Quando falta espaço, informa `missing_bytes`, encerra com código 2 e não
inicia a transferência simulada. Sem a opção, o teste usa espaço fictício.


## Teste USB no Windows

Use o [script g1x_usb.py](../tools/g1x_usb.py) na pasta extraída do nam2zoom
**v1.2.3 Windows x64**, ao lado de `nam2zoom.exe`. Feche o Guitar Lab,
o nam2zoom e outros programas MIDI. Conecte uma única G1X FOUR 2.00 em
modo normal, com alimentação estável. Abra o PowerShell nessa pasta.

```powershell
.\runtime\python\python.exe -B .\g1x_usb.py
```

**O teste grava na memória da pedaleira.** Enter cancela. Digitar
`TESTAR` autoriza a gravação temporária. O teste verifica a identidade e o
espaço e salva uma cópia local do índice. Com 24.540 a 32.719 bytes livres,
transfere 12.000 bytes inertes. A partir de 32.720 bytes livres, transfere
19.657 bytes, o tamanho do banco Compact original com um modelo. Com menos
de 24.540 bytes livres, encerra antes de gravar. Usa um nome
aleatório `ZTxxxxxx.TMP`, verifica a leitura, apaga o temporário e confere
o índice e o espaço livre. Os comandos de escrita e exclusão ficam restritos ao temporário.
Não precisa fornecer a captura. Nenhum efeito é registrado ou executado.

Não interrompa o processo nem desconecte o cabo. Uma falha pode deixar um
arquivo temporário ou uma sessão aberta. Nesse caso mantenha a alimentação
e a conexão USB e preserve a saída do terminal para diagnóstico.
`USB OK` confirma somente a transferência do tamanho indicado. Uma instalação
exige espaço adicional para atualizar o índice. O teste USB não avalia o DSP.

## Identificação pelo Windows

Use a pasta extraída do ZIP original nam2zoom-v1.2.3-windows-x64.zip.
SHA-256 852b1b9ff22fc04d379ee4d201ba0ee34508c468b89ccaa3daafbadf194ef6d8.
Feche o Guitar Lab e o nam2zoom, mantenha só a G1X FOUR ligada via USB em
modo normal e abra o PowerShell na pasta que contém nam2zoom.exe.

```powershell
.\runtime\python\python.exe -B .\tools\msplus.py identify
```

O comando original identificou o aparelho sem entrar no modo PC. Exemplo
de resposta no Windows para o firmware 2.00.

```text
Device ID: 0x00
Family: 0x006e
Model: 0x000d
Version: 2.00
```

O perfil de leitura corresponde a essa família, modelo e versão. A identificação
não comprova acesso ao catálogo nem autoriza uma transferência de escrita.

## Primeiro teste do catálogo com a versão portátil original

Na pasta de nam2zoom.exe execute o código em docs/read-g1x-v123.ps1 ou
cole o conteúdo diretamente no PowerShell. Não requer instalar o fork.
Use apenas uma G1X FOUR 2.00, em modo normal. O teste ativa o modo
PC temporariamente, baixa o índice duas vezes e confere o CRC de blocos,
o tamanho, a igualdade e a estrutura dos dados. Grava uma cópia validada
em uma subpasta nova no Windows. Não acessa os patches.

A referência do atualizador de fábrica 2.00 tem 8502 bytes, 148 entradas e
84 efeitos instalados. O SHA-256 da referência é
`9711bdc85f93d646dab0f40d0346bd12627f7b8c306322fb69b52c6d11970939`.
O catálogo real pode ter sido alterado pelo Guitar Lab. Um hash diferente
por si só não significa corrupção.

## Comparação local

Os números indicam o estado do índice. A leitura não testa cada binário nem
sua disponibilidade para download. Preserve o catálogo da própria pedaleira.

Para comparar duas cópias locais no fork, com a pasta tools no PYTHONPATH, use
`python -m nam2zoom compare-g1x referencia.zt2 FLST_SEQ.ZT2`. O comando associa
entradas por ID, verifica a ordem relativa, nome, versão e estado de instalação
e lista eventuais conflitos com o nome ou ID do banco NAM. Não acessa MIDI.
O eventual ensaio de inclusão deve partir dos bytes do arquivo do usuário.

## Testes do fork

Use o código da branch `g1x-four`. A versão Compact usada aqui tem 14 camadas.
A v2.0.1 do projeto original usa o A2 Lite com 23 camadas e outros arquivos de banco.
Mantenha a instalação usada para converter capturas em uma pasta separada.

Trabalhe em uma **cópia** do [pacote original v1.2.3 para Windows x64](https://github.com/freelender/nam-to-zoom/releases/tag/v1.2.3).
Na raiz deste repositório, use o SDK .NET 10 para compilar a interface.

```powershell
dotnet build apps/nam2zoom-avalonia -r win-x64 -c Release --self-contained
```

Copie `apps/nam2zoom-avalonia/bin/Release/net10.0/win-x64/nam2zoom.dll`
para a pasta que contém `nam2zoom.exe`. Mescle a pasta `tools` desta branch
com a pasta `tools` da cópia, preservando os outros arquivos da distribuição.
Inicie o aplicativo nessa cópia. Use apenas os controles de leitura e
simulação para a G1X FOUR.

* **Read G1X catalogue** abre uma sessão temporária no modo PC mediante
  identidade compatível, lê apenas FLST_SEQ.ZT2 duas vezes e confere os
  CRCs e os 8502 bytes. Salva a cópia e o relatório numa nova pasta local.
  Não lê patches. A cópia é do índice, sem os binários de efeitos.
* **Check G1X bank** verifica um banco Compact de um modelo com o respectivo
  ícone. Requer o modelo-base exato da v1.2.3. A prévia em memória usa um ícone BMP monocromático
  de 47 × 30 pixels, ajusta o destino e recalcula o CRC. Preserva o código DSP. O comando Build effect original continua gerando
  arquivos para MS Plus. A instalação pelo aplicativo permanece desativada.
* **Simulate G1X** usa um banco e um catálogo já presentes no computador.
  O mecanismo de transferência do projeto recebe um armazenamento fictício.
  O ensaio inclui apenas ZD2 com ícone interno, hipótese baseada na imagem
  de fábrica. A simulação verifica a ordem de cópia, a leitura de retorno,
  a remoção e a restauração exata do índice. Não representa o tempo de
  gravação da flash, quedas de energia ou recuperação física.

## Blocos independentes

O FIR em `dsp/standalone_ir` é a referência em C para testar a rotina de
gabinete em `dsp/g1x_four/cab.c`. Não selecione Cabinet IR durante o treino do NAM se quiser
manter as etapas separadas. Essa opção original incorpora o gabinete ao NAM.
O teste test_g1x_chain liga o núcleo Compact ao FIR em blocos de 16 amostras,
com pesos sintéticos e WAV de teste. O limite de 1536 coeficientes reproduz o
limite do leitor WAV do projeto. A carga e a memória disponíveis na pedaleira
ainda não foram medidas. O usuário confirmou que o VXTB3 e o IR Lite
funcionam juntos sem sobrecarga. A reinicialização com o par salvo e o uso
de outros amplificadores ainda precisam de teste físico.

## Validação local

Os testes abaixo usam um catálogo sintético e uma conexão MIDI simulada.
No Linux, use Python com `construct`, `mido`, `numpy`, `scipy` e `soundfile`,
além de um compilador C disponível como `cc`. Copie a pasta
`.tooling/stomphacks` do pacote portátil v1.2.3 para o mesmo caminho na raiz
do repositório. Execute o comando a partir dessa raiz.

```sh
PYTHONPATH=tools:tests python3 -m unittest test_g1x test_g1x_session test_g1x_chain
```

Somente o teste da referência de fábrica requer `G1X_STOCK_CATALOGUE`.
Para incluí-lo, defina essa variável com o caminho do arquivo de fábrica
2.00 descrito acima. Não use o catálogo personalizado da pedaleira nesse teste.

A inspeção do banco no código-fonte usa `release/precompiled/compact` na
ausência de `release/templates`. O pacote portátil exige `release/templates`.
O verificador confere o SHA-256 do modelo-base e do ícone nos dois casos.

Para a suíte completa do projeto, use os fontes do StompHacks e do
zoom-zt2 nas revisões de `release/dependencies.json` com as correções
aplicadas por `release/build_cross_platform.py`. O teste de ícones precisa
de `convert_zic.py`, ausente no ZIP portátil.
