import SwiftData
import XCTest
@testable import LePraMim

/// Critério 8.1: a Share Extension e o app abrem o mesmo store (caminho do App Group).
@MainActor
final class StoreLocationTests: XCTestCase {
    /// O Info.plist da extensão embarcada declara o mesmo App Group do app,
    /// então os dois resolvem o mesmo caminho de store.
    func testShareExtensionUsesSameAppGroupAndStorePath() throws {
        let appexInfo = Bundle.main.bundleURL
            .appending(path: "PlugIns/LePraMimShare.appex/Info.plist")
        let data = try Data(contentsOf: appexInfo)
        let plist = try XCTUnwrap(try PropertyListSerialization.propertyList(from: data, format: nil) as? [String: Any])
        let extensionGroup = try XCTUnwrap(plist["AppGroupIdentifier"] as? String)

        XCTAssertEqual(extensionGroup, AppGroup.identifier)
        // O sistema resolve o container do App Group: o store não caiu no
        // fallback de Application Support.
        let groupURL = try XCTUnwrap(
            FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: extensionGroup)
        )
        XCTAssertTrue(LocalStore.storeURL().path.hasPrefix(groupURL.path))
        XCTAssertEqual(LocalStore.storeURL(groupIdentifier: extensionGroup), LocalStore.storeURL())
        XCTAssertEqual(LocalStore.storeURL().lastPathComponent, "LePraMim.store")
    }

    /// O store em disco abre com a `SchemaV1` e o plano de migração.
    func testOnDiskContainerOpens() throws {
        XCTAssertNoThrow(try LocalStore.makeContainer())
    }
}
