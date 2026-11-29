import XCTest
@testable import LePraMim

/// Testes da fila "Ouvir hoje" (R25, épico 8.14).
final class ListenTodayStoreTests: XCTestCase {
    private var defaults: UserDefaults!
    private var suite = ""

    override func setUp() {
        suite = "ouvir-hoje-\(UUID().uuidString)"
        defaults = UserDefaults(suiteName: suite)
    }

    override func tearDown() {
        defaults.removePersistentDomain(forName: suite)
    }

    /// Entra no fim, na ordem, sem duplicar.
    func testAddKeepsOrderWithoutDuplicates() {
        let store = ListenTodayStore(defaults: defaults)
        let (first, second) = (UUID(), UUID())
        store.add(first)
        store.add(second)
        store.add(first)
        XCTAssertEqual(store.ids, [first, second])
        XCTAssertTrue(store.contains(second))
    }

    /// Reordenar como o `onMove` (arrastar para baixo e para cima).
    func testMove() {
        let store = ListenTodayStore(defaults: defaults)
        let items = (0..<4).map { _ in UUID() }
        items.forEach(store.add)
        store.move(fromOffsets: [0], toOffset: 3)
        XCTAssertEqual(store.ids, [items[1], items[2], items[0], items[3]])
        store.move(fromOffsets: [3], toOffset: 0)
        XCTAssertEqual(store.ids, [items[3], items[1], items[2], items[0]])
    }

    /// Remover um e limpar tudo.
    func testRemoveAndClear() {
        let store = ListenTodayStore(defaults: defaults)
        let (first, second) = (UUID(), UUID())
        store.add(first)
        store.add(second)
        store.remove(first)
        XCTAssertEqual(store.ids, [second])
        store.clear()
        XCTAssertTrue(store.ids.isEmpty)
    }

    /// Itens apagados ou arquivados saem da fila.
    func testPrune() {
        let store = ListenTodayStore(defaults: defaults)
        let (kept, gone) = (UUID(), UUID())
        store.add(gone)
        store.add(kept)
        store.prune(keeping: [kept])
        XCTAssertEqual(store.ids, [kept])
    }

    /// Achado 2: a T24 mostra só itens visíveis; reordenar pela posição na
    /// tela grava a ordem da tela (ids escondidos saem), sem pegar o item errado.
    func testMoveVisibleDropsHiddenIDs() {
        let store = ListenTodayStore(defaults: defaults)
        let (first, hidden, second, third) = (UUID(), UUID(), UUID(), UUID())
        [first, hidden, second, third].forEach(store.add)
        store.move(visible: [first, second, third], fromOffsets: [2], toOffset: 0)
        XCTAssertEqual(store.ids, [third, first, second])
    }
}
