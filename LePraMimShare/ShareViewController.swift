import UIKit

/// Controlador da Share Extension (tela T22).
/// No épico 8.0 só fecha a folha; a gravação na caixa de entrada do App Group
/// (regra R4) entra no épico 8.2.
final class ShareViewController: UIViewController {
    /// Ao aparecer, encerra o pedido sem gravar nada. Não recebe nem devolve valor.
    override func viewDidAppear(_ animated: Bool) {
        super.viewDidAppear(animated)
        extensionContext?.completeRequest(returningItems: nil)
    }
}
