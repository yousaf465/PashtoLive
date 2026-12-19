import SwiftUI
import WebKit
import AVFoundation

struct OnlineView: UIViewRepresentable {
    final class Bridge: NSObject, WKScriptMessageHandler, WKNavigationDelegate {
        weak var web: WKWebView?
        let mic = Speech()
        var closed = false
        func userContentController(_ controller: WKUserContentController, didReceive message: WKScriptMessage) {
            guard !closed, message.frameInfo.isMainFrame, let value = message.body as? String else { return }
            if message.name == "copyText" { UIPasteboard.general.string = value; return }
            if value == "start", UIApplication.shared.applicationState == .active { mic.start() }
            else { mic.stop() }
        }
        func webView(_ webView: WKWebView, decidePolicyFor action: WKNavigationAction, decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
            decisionHandler(action.request.url?.isFileURL == true ? .allow : .cancel)
        }
        @objc func pause() {
            DispatchQueue.main.async { [weak self] in
                self?.mic.stop()
                self?.web?.evaluateJavaScript("if(window.interrupted)interrupted()")
            }
        }
        func send(_ samples: [Float]) {
            let pcm = samples.map { Int16(max(-1,min(1,$0))*32767).littleEndian }
            let data = pcm.withUnsafeBytes { Data($0).base64EncodedString() }
            web?.evaluateJavaScript("sendPCM('\(data)')")
        }
    }
    func makeCoordinator() -> Bridge { Bridge() }
    func makeUIView(context: Context) -> WKWebView {
        let bridge = context.coordinator
        let config = WKWebViewConfiguration()
        config.websiteDataStore = .nonPersistent()
        for name in ["microphone","copyText"] { config.userContentController.add(bridge,name:name) }
        let view = WKWebView(frame:.zero,configuration:config)
        bridge.web = view
        view.navigationDelegate = bridge
        bridge.mic.forward = { [weak bridge] in bridge?.send($0) }
        bridge.mic.failed = { [weak bridge] in bridge?.pause() }
        for name in [UIApplication.didEnterBackgroundNotification,AVAudioSession.interruptionNotification] {
            NotificationCenter.default.addObserver(bridge,selector:#selector(Bridge.pause),name:name,object:nil)
        }
        if let url = Bundle.main.url(forResource:"index",withExtension:"html",subdirectory:"online") {
            view.loadFileURL(url,allowingReadAccessTo:url.deletingLastPathComponent())
        } else { view.loadHTMLString("Missing online assets",baseURL:nil) }
        return view
    }
    func updateUIView(_ view: WKWebView, context: Context) {}
    static func dismantleUIView(_ view: WKWebView, coordinator: Bridge) {
        coordinator.closed = true
        coordinator.mic.stop()
        NotificationCenter.default.removeObserver(coordinator)
        view.configuration.userContentController.removeAllScriptMessageHandlers()
        view.stopLoading()
    }
}
