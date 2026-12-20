import Foundation

// Synthesized Decodable accepts absent optionals and ignores unknown fields.
// Inspect the wire keys before decoding to enforce v1's closed objects.
private struct WireKey: CodingKey {
    let stringValue: String
    var intValue: Int? { nil }
    init(stringValue: String) { self.stringValue = stringValue }
    init?(intValue: Int) { nil }
}

private extension Decoder {
    func checkedContainer<Key: CodingKey & CaseIterable>(
        _ type: Key.Type
    ) throws -> KeyedDecodingContainer<Key> {
        let keys = try container(keyedBy: WireKey.self).allKeys
        guard Set(keys.map(\.stringValue)) == Set(type.allCases.map(\.stringValue)) else {
            throw DecodingError.dataCorrupted(.init(
                codingPath: codingPath, debugDescription: "Missing or unexpected capture fields"
            ))
        }
        return try container(keyedBy: type)
    }
}

public struct Crop: Decodable {
    public let left, top, right, bottom: Int

    fileprivate enum CodingKeys: String, CodingKey, CaseIterable { case left, top, right, bottom }
}

public struct Frame: Decodable {
    public let sessionId, sourceId, frameId: UUID
    public let captureMonotonicNs, mediaPtsUs: Int64?
    public let width, height, rotationDegrees: Int
    public let crop: Crop
    public let mirror: Bool
    public let pixelFormat: String
    public let intrinsics: [Double]?
    public let calibrationId: UUID?

    fileprivate enum CodingKeys: String, CodingKey, CaseIterable {
        case sessionId = "session_id", sourceId = "source_id", frameId = "frame_id"
        case captureMonotonicNs = "capture_monotonic_ns", mediaPtsUs = "media_pts_us"
        case width, height, rotationDegrees = "rotation_degrees", crop, mirror
        case pixelFormat = "pixel_format", intrinsics, calibrationId = "calibration_id"
    }
}

public struct Observation: Decodable {
    public let schemaVersion: Int
    public let id, evidenceFrameId: UUID
    public let modelVersion, coordinateSpace, visibility: String
    public let trackId: String?
    public let geometry: [Double]?
    public let confidence, uncertainty: Double?

    fileprivate enum CodingKeys: String, CodingKey, CaseIterable {
        case schemaVersion = "schema_version", id, evidenceFrameId = "evidence_frame_id"
        case modelVersion = "model_version", coordinateSpace = "coordinate_space"
        case visibility, trackId = "track_id", geometry, confidence, uncertainty
    }
}

public struct CaptureSample: Decodable {
    public let frame: Frame
    public let observation: Observation

    public static func parse(_ data: Data) throws -> CaptureSample {
        try JSONDecoder().decode(Self.self, from: data)
    }

    private enum CodingKeys: CodingKey, CaseIterable { case frame, observation }

    public init(from decoder: Decoder) throws {
        let fields = try decoder.checkedContainer(CodingKeys.self)
        let frameDecoder = try fields.superDecoder(forKey: .frame)
        let frameFields = try frameDecoder.checkedContainer(Frame.CodingKeys.self)
        _ = try frameFields.superDecoder(forKey: .crop).checkedContainer(Crop.CodingKeys.self)
        let observationDecoder = try fields.superDecoder(forKey: .observation)
        _ = try observationDecoder.checkedContainer(Observation.CodingKeys.self)
        frame = try Frame(from: frameDecoder)
        observation = try Observation(from: observationDecoder)
        let crop = frame.crop
        guard frame.captureMonotonicNs != nil || frame.mediaPtsUs != nil,
              (frame.captureMonotonicNs ?? 0) >= 0,
              [0, 90, 180, 270].contains(frame.rotationDegrees),
              crop.left >= 0, crop.left < crop.right, crop.right <= frame.width,
              crop.top >= 0, crop.top < crop.bottom, crop.bottom <= frame.height,
              frame.intrinsics == nil || frame.intrinsics?.count == 5,
              ["YUV_420_888", "UNKNOWN"].contains(frame.pixelFormat),
              observation.schemaVersion == 1, observation.modelVersion == "fake-v1",
              observation.evidenceFrameId == frame.frameId,
              observation.coordinateSpace == "BUFFER_PIXELS",
              observation.visibility == "UNKNOWN", observation.trackId == nil,
              observation.geometry == nil, observation.confidence == nil,
              observation.uncertainty == nil else {
            throw DecodingError.dataCorrupted(.init(
                codingPath: decoder.codingPath, debugDescription: "Invalid HELTO capture sample"
            ))
        }
    }
}
