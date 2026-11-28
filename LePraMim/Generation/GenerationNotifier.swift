import UserNotifications

/// Notificações da geração (assunção A8, N1): sem notificação por padrão;
/// a permissão é pedida só na primeira geração longa (mais de 10 trechos), e o
/// aviso "Geração pausada: <título>" só sai se a pessoa autorizou.
struct GenerationNotifier: Sendable {
    /// Trechos a partir dos quais a geração é "longa" (A8).
    static let longGenerationChunks = 10
    private static let askedKey = "pediuNotificacao"
    private let suiteName: String?

    /// Usa o `UserDefaults` do App Group para lembrar que já pediu.
    init(suiteName: String? = AppGroup.identifier) {
        self.suiteName = suiteName
    }

    /// Pede permissão uma única vez, na primeira geração com mais de 10 trechos.
    func requestIfNeeded(totalChunks: Int) async {
        let defaults = suiteName.flatMap(UserDefaults.init(suiteName:)) ?? .standard
        guard totalChunks > Self.longGenerationChunks, !defaults.bool(forKey: Self.askedKey) else { return }
        defaults.set(true, forKey: Self.askedKey)
        _ = try? await UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound])
    }

    /// N1: avisa que a geração pausou por erro, se a pessoa autorizou.
    func notifyPaused(title: String) async {
        let center = UNUserNotificationCenter.current()
        guard await center.notificationSettings().authorizationStatus == .authorized else { return }
        let content = UNMutableNotificationContent()
        content.body = GenerationMessages.notificacaoPausada(title)
        try? await center.add(UNNotificationRequest(identifier: UUID().uuidString, content: content, trigger: nil))
    }
}
