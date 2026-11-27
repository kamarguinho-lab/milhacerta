# MilhaCerta ✈️

App Android para buscar passagens com milhas (estilo seats.aero) e mostrar **a forma mais barata de conseguir os pontos** para cada passagem.

## O que faz
- **Busca** disponibilidade de prêmio por origem/destino, período, cabine e voo direto (vários aeroportos separados por vírgula, ex.: `DUB,ORK` → `GRU,VCP`).
- **Ordena pelo custo real** para conseguir as milhas, não só pela quantidade de milhas.
- **Plano de compra**: usa primeiro o saldo do próprio programa, depois os pontos que você já tem nos bancos (Livelo, Esfera…), e calcula quanto comprar pelo caminho mais barato (compra direta × compra no banco + transferência com bônus).
- **Detalhe** com voos, taxas, custo total estimado (milhas + taxas) e links para reservar.
- **Carteira** com seus saldos, **Preços e bônus** editáveis (promoções mudam toda semana), moeda BRL/EUR/USD.
- **Atualizar** o app direto pelo GitHub Releases.

## Dados
- Disponibilidade: API de parceiros do [seats.aero](https://developers.seats.aero) (busca em cache). Precisa de **assinatura Pro** e da sua chave pessoal (até 1.000 chamadas/dia, uso não comercial). A chave fica só no celular.
- Preços, câmbio e transferências: [`data/pontos.json`](data/pontos.json). O app baixa esse arquivo do GitHub ao abrir, então dá para atualizar preços e bônus **sem gerar APK novo**. Os valores são de referência — confira antes de comprar.

### Formato do `pontos.json`
```json
{
  "atualizado": "2026-11-27",
  "moedaBase": "BRL",
  "cambio": { "USD": 5.4, "EUR": 6.2 },
  "contas": [
    { "id": "livelo", "nome": "Livelo", "tipo": "banco", "compra": [ { "descricao": "Promo", "precoMilheiro": 30, "moeda": "BRL" } ] },
    { "id": "smiles", "nome": "Smiles (GOL)", "tipo": "programa", "compra": [] }
  ],
  "transferencias": [
    { "de": "livelo", "para": "smiles", "proporcao": 1, "bonus": 80, "validoAte": "2026-12-01", "obs": "" }
  ]
}
```
O `id` dos programas é o mesmo código `Source` do seats.aero (`smiles`, `azul`, `flyingblue`, `aeroplan`, `lifemiles`, …). Depois de `validoAte` o bônus passa a valer 0.

## Build
O GitHub Actions gera `MilhaCerta-<versão>.apk` a cada push. Com tag `v*` publica um Release.
Para assinar com o seu certificado, crie os secrets `RELEASE_KEYSTORE_BASE64`, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS` e `RELEASE_KEY_PASSWORD`. Sem eles o APK sai com chave de debug.

Teste da calculadora (Java puro):
```
javac -d test/out app/src/main/java/com/kamarguinho/milhacerta/core/*.java test/CalcTest.java && java -cp test/out CalcTest
```
