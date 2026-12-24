import Combine
import Observation

/// A model whose ``Told`` properties a view may show.
@MainActor
public protocol Telling: ObservableObject where ObjectWillChangePublisher == ObservableObjectPublisher {}

/// A property that views follow, on every system from iOS 15 on.
///
/// `@Observable` came with iOS 17, and the big app's views are drawn by it: they
/// read the model and are drawn anew when what they read changes. The small app
/// also runs where only `ObservableObject` is known. So a change tells both.
///
///     public final class LiveModel: Telling {
///         @Told public private(set) var live: [LiveInstrument] = []
///     }
@propertyWrapper
public struct Told<Value> {
    private var value: Value
    /// What Observation watches in the place of the value; `nil` before iOS 17.
    private let mark: AnyObject?

    public init(wrappedValue: Value) {
        value = wrappedValue
        if #available(iOS 17.0, macOS 14.0, *) { mark = Mark() } else { mark = nil }
    }

    @available(*, unavailable, message: "only a class that is Telling has such properties")
    public var wrappedValue: Value {
        get { fatalError() }
        set { fatalError() }
    }

    @MainActor
    public static subscript<Model: Telling>(
        _enclosingInstance model: Model, wrapped wrapped: ReferenceWritableKeyPath<Model, Value>,
        storage storage: ReferenceWritableKeyPath<Model, Told<Value>>
    ) -> Value {
        get {
            let told = model[keyPath: storage]
            if #available(iOS 17.0, macOS 14.0, *) { (told.mark as? Mark)?.read() }
            return told.value
        }
        set {
            let told = model[keyPath: storage]
            guard !isSame(told.value, newValue) else { return }
            if #available(iOS 17.0, macOS 14.0, *) { (told.mark as? Mark)?.change() }
            model.objectWillChange.send()
            model[keyPath: storage].value = newValue
        }
    }

    private static func isSame(_ one: Value, _ other: Value) -> Bool {
        func compare<T: Equatable>(_ one: T) -> Bool { other as? T == one }
        return (one as? any Equatable).map { compare($0) } ?? false
    }
}

@available(iOS 17.0, macOS 14.0, *)
@MainActor
@Observable
private final class Mark {
    private var changes = 0

    nonisolated init() {}
    func read() { _ = changes }
    func change() { changes &+= 1 }
}
