import MediaPlayer
import UIKit
import XCTest
@testable import LePraMim

/// Testes da ponte com a tela de bloqueio (critério 8.8).
final class NowPlayingBridgeTests: XCTestCase {
    /// Bug de 28/11/2026 (crash no aparelho): o iOS pede a capa ao
    /// `MPMediaItemArtwork` numa fila de fundo. O bloco da capa não pode
    /// exigir a fila principal, senão o app cai ao tocar um item com capa.
    @MainActor
    func testArtworkCanBeRenderedOffMainThread() async throws {
        let cover = UIGraphicsImageRenderer(size: CGSize(width: 8, height: 8)).pngData { context in
            UIColor.systemBlue.setFill()
            context.fill(CGRect(x: 0, y: 0, width: 8, height: 8))
        }
        let snapshot = PlayerSnapshot(
            itemID: UUID(), title: "Dom Casmurro", source: "dominiopublico.gov.br", urlOrigem: nil,
            cover: cover, position: 0, state: .naoOuvido, totalCharacters: 10, generation: nil,
            errorCode: nil, errorMessage: nil, failedChunk: nil, chunks: []
        )
        let bridge = NowPlayingBridge()
        bridge.update(snapshot, duration: 10, elapsed: 0, rate: 1)
        defer { bridge.clear() }
        let info = MPNowPlayingInfoCenter.default().nowPlayingInfo
        nonisolated(unsafe) let artwork = try XCTUnwrap(info?[MPMediaItemPropertyArtwork] as? MPMediaItemArtwork)
        let rendered = expectation(description: "capa desenhada fora da fila principal")
        DispatchQueue.global().async {
            if artwork.image(at: CGSize(width: 8, height: 8)) != nil { rendered.fulfill() }
        }
        await fulfillment(of: [rendered], timeout: 5)
    }
}
