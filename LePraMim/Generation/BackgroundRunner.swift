import BackgroundTasks
import UIKit

/// Segundo plano da geração (regra R12, `Generation/BackgroundRunner`).
/// - iOS 26+: `BGContinuedProcessingTask` com título = título do item e
///   progresso = trechos prontos / total; o sistema mostra o progresso.
/// - iOS 18–25: `beginBackgroundTask`; ao expirar, a geração fica `gerando`
///   e retoma pela R11 na próxima abertura.
@MainActor
final class BackgroundRunner {
    /// Prefixo dos identificadores (`BGTaskSchedulerPermittedIdentifiers`).
    static var identifierPrefix: String { (Bundle.main.bundleIdentifier ?? "com.dablab.lepramim") + ".geracao" }

    /// Chamado quando o sistema encerra o tempo em segundo plano.
    var onExpiration: (@MainActor () -> Void)?

    private var legacyTask: UIBackgroundTaskIdentifier = .invalid
    private var continuedTask: AnyObject?
    private var currentIdentifier: String?

    /// Começa (ou atualiza) o trabalho em segundo plano da geração.
    func begin(_ info: GenerationInfo) {
        if #available(iOS 26, *) {
            beginContinued(info)
        } else if legacyTask == .invalid {
            legacyTask = UIApplication.shared.beginBackgroundTask(withName: "Gerar áudio") { [weak self] in
                self?.onExpiration?()
                self?.end()
            }
        }
    }

    /// Atualiza o progresso mostrado pelo sistema (iOS 26).
    func update(_ info: GenerationInfo) {
        guard #available(iOS 26, *), let task = continuedTask as? BGContinuedProcessingTask else { return }
        task.progress.totalUnitCount = Int64(info.total)
        task.progress.completedUnitCount = Int64(info.ready)
        task.updateTitle(info.title, subtitle: GenerationMessages.progresso(info.ready, de: info.total))
    }

    /// Termina o trabalho em segundo plano.
    func end(success: Bool = true) {
        if #available(iOS 26, *), let task = continuedTask as? BGContinuedProcessingTask {
            task.setTaskCompleted(success: success)
        }
        continuedTask = nil
        currentIdentifier = nil
        if legacyTask != .invalid {
            UIApplication.shared.endBackgroundTask(legacyTask)
            legacyTask = .invalid
        }
    }

    /// Submete o `BGContinuedProcessingTask` da geração (uma vez por geração).
    @available(iOS 26, *)
    private func beginContinued(_ info: GenerationInfo) {
        let identifier = "\(Self.identifierPrefix).\(info.id.uuidString)"
        guard currentIdentifier != identifier else { return update(info) }
        end()
        currentIdentifier = identifier
        BGTaskScheduler.shared.register(forTaskWithIdentifier: identifier, using: .main) { [weak self] task in
            MainActor.assumeIsolated {
                guard let self, let task = task as? BGContinuedProcessingTask else { return }
                self.continuedTask = task
                task.expirationHandler = { [weak self] in
                    Task { @MainActor in
                        self?.onExpiration?()
                        self?.end(success: false)
                    }
                }
                self.update(info)
            }
        }
        let request = BGContinuedProcessingTaskRequest(
            identifier: identifier, title: info.title,
            subtitle: GenerationMessages.progresso(info.ready, de: info.total)
        )
        request.strategy = .queue
        try? BGTaskScheduler.shared.submit(request)
    }
}
