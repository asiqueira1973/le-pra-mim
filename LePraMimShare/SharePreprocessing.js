// Roda na página aberta no Safari quando a pessoa toca em Compartilhar > Lê pra Mim.
// Devolve o endereço, o título e o HTML já renderizado (com o login da pessoa, RK7).
// A extensão só grava isso na caixa de entrada; a extração acontece no app (regra R4).
var SharePreprocessing = function() {};
SharePreprocessing.prototype = {
  run: function(args) {
    args.completionFunction({
      url: document.URL,
      title: document.title,
      html: document.documentElement.outerHTML
    });
  },
  finalize: function(args) {}
};
var ExtensionPreprocessingJS = new SharePreprocessing;
