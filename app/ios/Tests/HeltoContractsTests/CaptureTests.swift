import Foundation
import HeltoContracts
import XCTest

final class CaptureTests: XCTestCase {
    private func fixture(_ name: String) throws -> Data {
        let folder = URL(fileURLWithPath: #filePath).deletingLastPathComponent()
        return try Data(contentsOf: folder.appendingPathComponent("../../../../contracts/fixtures/\(name).json"))
    }

    func testCameraKeepsNanosecondsAndHasNoInventedMediaTime() throws {
        let sample = try CaptureSample.parse(fixture("camera"))
        XCTAssertEqual(sample.frame.captureMonotonicNs, 9_007_199_254_740_993)
        XCTAssertNil(sample.frame.mediaPtsUs)
        XCTAssertEqual(sample.frame.crop.top, 60)
        XCTAssertEqual(sample.observation.evidenceFrameId, sample.frame.frameId)
        XCTAssertEqual(sample.observation.visibility, "UNKNOWN")
        XCTAssertNil(sample.observation.confidence)
    }

    func testGalleryKeepsPresentationTime() throws {
        let sample = try CaptureSample.parse(fixture("gallery"))
        XCTAssertEqual(sample.frame.mediaPtsUs, 4_000_000_123)
        XCTAssertNil(sample.frame.captureMonotonicNs)
    }

    func testNullableFieldsMustBeExplicitAndRawBuffersAreRejected() throws {
        let sample = try XCTUnwrap(JSONSerialization.jsonObject(with: fixture("camera")) as? [String: Any])
        for section in ["frame", "observation"] {
            let fields = try XCTUnwrap(sample[section] as? [String: Any])
            for key in Array(fields.keys) + ["pixels"] {
                var changed = sample
                var values = fields
                if key == "pixels" { values[key] = [1, 2, 3] } else { values.removeValue(forKey: key) }
                changed[section] = values
                let data = try JSONSerialization.data(withJSONObject: changed)
                XCTAssertThrowsError(try CaptureSample.parse(data), key)
            }
        }
    }

    func testRejectsUnsupportedVersionAndMissingTime() throws {
        let data = try fixture("camera")
        for (from, to) in [("schema_version\": 1", "schema_version\": 2"), ("9007199254740993", "null")] {
            let changed = String(decoding: data, as: UTF8.self).replacingOccurrences(of: from, with: to)
            XCTAssertThrowsError(try CaptureSample.parse(Data(changed.utf8)))
        }
    }
}
