import MLKitCommon
import SwiftUI
import AVFoundation
import CryptoKit
import MLKitTranslate
import whisper
import UniformTypeIdentifiers

final class Decoder {
    var context: OpaquePointer?
    deinit { if let context { whisper_free(context) } }
    func run(_ samples: [Float], path: String) -> String? {
        if context == nil {
            context = whisper_init_from_file_with_params(path, whisper_context_default_params())
        }
        guard let context else { return nil }
        var p = whisper_full_default_params(WHISPER_SAMPLING_GREEDY)
        p.translate = true
        p.no_context = true
        p.no_timestamps = true
        p.print_progress = false
        p.print_realtime = false
        p.n_threads = 3
        return "ps".withCString { lang in
            p.language = lang
            let code = samples.withUnsafeBufferPointer {
                whisper_full(context, p, $0.baseAddress, Int32($0.count))
            }
            guard code == 0 else { return nil }
            var result = ""
            for i in 0..<whisper_full_n_segments(context) {
                if let t = whisper_full_get_segment_text(context, i) { result += String(cString: t) }
            }
            return result.trimmingCharacters(in: .whitespacesAndNewlines)
        }
    }
}

struct Line: Identifiable {
    let id = UUID()
    let english: String
    var urdu: String?
}

final class Speech: ObservableObject {
    static let file = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("model.bin")
    @Published var ready = FileManager.default.fileExists(atPath: Speech.file.path)
    @Published var busy = false
    @Published var listening = false
    @Published var status = "Speak in short phrases and pause."
    @Published var lines = [Line]()
    @Published var mode = 0
    @Published var urduReady = false
    @Published var preparing = false
    let engine = AVAudioEngine()
    let queue = DispatchQueue(label: "speech.decode", qos: .userInitiated)
    let decoder = Decoder()
    let translator = Translator.translator(options: TranslatorOptions(sourceLanguage: .english, targetLanguage: .urdu))
    var audio = [Float]()
    var quiet = 0, pending = 0, epoch = 0, session = 0

    func install(_ local: URL? = nil) {
        busy = true
        status = local == nil ? "Downloading • Keep the app open" : "Checking model…"
        Task.detached { [self] in
            do {
                let scoped = local?.startAccessingSecurityScopedResource() == true
                defer { if scoped { local?.stopAccessingSecurityScopedResource() } }
                let source: URL
                if let local { source = local }
                else {
                    let url = URL(string: "https://huggingface.co/ggerganov/whisper/resolve/main/ggml-large-v3-q5_0.bin")!
                    let (tmp,response) = try await URLSession.shared.download(from: url)
                    guard (response as? HTTPURLResponse)?.statusCode == 200 else { throw URLError(.badServerResponse) }
                    source = tmp
                }
                let handle = try FileHandle(forReadingFrom: source)
                defer { try? handle.close() }
                var hash = Insecure.SHA1()
                while let data = try handle.read(upToCount: 1048576), !data.isEmpty { hash.update(data: data) }
                guard hash.finalize().map({String(format:"%02x",$0)}).joined() == "e6e2ed78495d403bef4b7cff42ef4aaadcfea8de" else { throw URLError(.cannotDecodeContentData) }
                let fm = FileManager.default
                var dest = Self.file
                try fm.createDirectory(at: dest.deletingLastPathComponent(), withIntermediateDirectories: true)
                let part = dest.appendingPathExtension("part")
                try? fm.removeItem(at: part)
                try fm.copyItem(at: source, to: part)
                try fm.moveItem(at: part, to: dest)
                var flags = URLResourceValues()
                flags.isExcludedFromBackup = true
                try? dest.setResourceValues(flags)
                await MainActor.run { self.ready = true; self.busy = false; self.status = "Speech model ready" }
            } catch {
                await MainActor.run { self.busy = false; self.status = "Setup failed. Check storage or import ggml-large-v3-q5_0.bin." }
            }
        }
    }
    func prepareUrdu() {
        preparing = true
        translator.downloadModelIfNeeded(with: ModelDownloadConditions(allowsCellularAccess: true, allowsBackgroundDownloading: true)) { error in
            DispatchQueue.main.async {
                self.preparing = false
                self.urduReady = error == nil
                if error != nil { self.status = "Urdu setup failed. Check connection." }
                else { for row in self.lines where row.urdu == nil { self.translate(row) } }
            }
        }
    }
    func translate(_ row: Line) {
        translator.translate(row.english) { text, _ in
            DispatchQueue.main.async {
                if let i = self.lines.firstIndex(where: { $0.id == row.id }) {
                    self.lines[i].urdu = text ?? "Translation unavailable"
                }
            }
        }
    }
    var forward: (([Float]) -> Void)?
    var failed: (() -> Void)?
    func start() {
        let token = session
        AVAudioSession.sharedInstance().requestRecordPermission { ok in
            DispatchQueue.main.async {
                guard token == self.session, !self.listening else { return }
                guard ok else { self.failed?(); self.status = "Enable microphone access in Settings."; return }
                do {
                    let s = AVAudioSession.sharedInstance()
                    try s.setCategory(.record, mode: .measurement)
                    try s.setActive(true)
                    let input = self.engine.inputNode
                    let format = input.outputFormat(forBus: 0)
                    guard format.sampleRate > 0, format.channelCount > 0 else { throw URLError(.unknown) }
                    let ratio = format.sampleRate / 16000
                    input.installTap(onBus: 0, bufferSize: 2048, format: format) { buffer, _ in
                        guard let ptr = buffer.floatChannelData?[0] else { return }
                        let count = Int(buffer.frameLength)
                        let samples = (0..<Int(Double(count)/ratio)).map { i -> Float in
                            let a = Int(Double(i)*ratio)
                            let b = min(count,max(a+1,Int(Double(i+1)*ratio)))
                            var sum: Float = 0
                            for j in a..<b { sum += ptr[j] }
                            return sum / Float(b-a)
                        }
                        DispatchQueue.main.async { if token == self.session && self.listening { self.receive(samples) } }
                    }
                    self.listening = true
                    try self.engine.start()
                    self.status = "Listening • Pashto"
                } catch { self.stop(); self.failed?(); self.status = "Microphone unavailable" }
            }
        }
    }
    func stop() {
        session += 1
        guard listening else { return }
        listening = false
        engine.stop()
        engine.inputNode.removeTap(onBus: 0)
        try? AVAudioSession.sharedInstance().setActive(false)
        flush()
        status = pending > 0 ? "Finishing captions…" : "Stopped"
    }
    func receive(_ x: [Float]) {
        if let forward { forward(x); return }
        let voiced = x.reduce(Float(0)) { $0 + $1*$1 } > Float(x.count)*0.000025
        if !voiced && audio.isEmpty { return }
        audio += x
        quiet = voiced ? 0 : quiet+x.count
        if quiet > 11200 || audio.count >= 160000 { flush() }
    }
    func flush() {
        let samples = audio, generation = epoch, duration = audio.count-quiet
        audio = []; quiet = 0
        guard duration >= 4000 else { return }
        guard pending < 3 else { stop(); status = "Processing backlog. Repeat the last phrase."; return }
        pending += 1
        status = "Translating…"
        queue.async {
            let result = self.decoder.run(samples,path: Speech.file.path)
            DispatchQueue.main.async {
                self.pending -= 1
                guard generation == self.epoch else { return }
                self.status = self.pending > 0 ? "Translating…" : (self.listening ? "Listening • Pashto" : "Stopped")
                guard let result, !result.isEmpty else { self.status = "No translation. Try again."; return }
                let row = Line(english: result)
                self.lines.insert(row,at: 0)
                if self.urduReady { self.translate(row) }
            }
        }
    }
}

@main struct PashtoLive: App {
    @StateObject var speech = Speech()
    @State var importing = false
    @Environment(\.scenePhase) var phase
    var body: some Scene {
        WindowGroup {
            NavigationStack {
                VStack(spacing: 14) {
                    NavigationLink("Online live translation") { OnlineView().navigationTitle("Online").navigationBarTitleDisplayMode(.inline) }.disabled(speech.listening)
                    Text("Experimental • Captions can be delayed or incorrect. Verify important details.").font(.footnote).foregroundColor(.secondary)
                    Picker("Captions", selection: $speech.mode) {
                        Text("English").tag(0); Text("اردو").tag(1); Text("Both").tag(2)
                    }.pickerStyle(.segmented)
                    if !speech.ready {
                        Button("Download speech model • 1.1 GB") { speech.install() }.disabled(speech.busy)
                        Button("Import model from Files") { importing = true }.disabled(speech.busy)
                    }
                    if speech.mode != 0 && !speech.urduReady {
                        Button(speech.preparing ? "Preparing Urdu…" : "Prepare offline Urdu") { speech.prepareUrdu() }.disabled(speech.preparing)
                    }
                    Text(speech.status).font(.subheadline)
                    Button { if speech.listening { speech.stop() } else { speech.start() } } label: {
                        Label(speech.listening ? "Stop listening" : "Start listening",systemImage: speech.listening ? "stop.fill" : "mic.fill").frame(maxWidth:.infinity)
                    }.buttonStyle(.borderedProminent).controlSize(.large).disabled(!speech.ready)
                    ScrollView {
                        LazyVStack {
                            ForEach(speech.lines) { row in
                                VStack(alignment:.leading,spacing:10) {
                                    if speech.mode != 1 { Text(row.english).font(.title3) }
                                    if speech.mode != 0 { Text(row.urdu ?? (speech.urduReady ? "…" : "Prepare Urdu above")).font(.title2).frame(maxWidth:.infinity,alignment:.trailing) }
                                }.textSelection(.enabled).frame(maxWidth:.infinity,alignment:.leading).padding().background(.thinMaterial,in: RoundedRectangle(cornerRadius:16))
                            }
                        }
                    }
                    HStack {
                        Button("Copy") {
                            UIPasteboard.general.string = speech.lines.reversed().map { row in
                                [speech.mode == 1 ? nil : row.english, speech.mode == 0 ? nil : row.urdu].compactMap { $0 }.joined(separator:"\n")
                            }.joined(separator:"\n\n")
                        }
                        Spacer()
                        Button("Clear",role:.destructive) { speech.epoch += 1; speech.lines.removeAll(); speech.audio = []; speech.quiet = 0 }
                    }
                }.padding().navigationTitle("Pashto Live • پښتو")
            }.tint(.teal)
            .fileImporter(isPresented:$importing,allowedContentTypes:[.data]) { result in
                if case .success(let url) = result { speech.install(url) }
            }
            .onChange(of:phase) { if $0 == .background { speech.stop() } }
            .onReceive(NotificationCenter.default.publisher(for:AVAudioSession.interruptionNotification)) { _ in speech.stop() }
        }
    }
}
