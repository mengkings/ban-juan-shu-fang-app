import SwiftUI
import AVFoundation

@main
struct BanJuanShuFangApp: App {
    init() {
        // 听书保活：声明 playback 类别，配合 Info.plist 的 audio 后台模式。
        // 如实说明：WKWebView 里的 <audio> 在锁屏/切后台后是否持续播放，
        // 受 iOS 系统与网页播放状态影响，不能保证与原生播放器一致。
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .spokenAudio)
        try? AVAudioSession.sharedInstance().setActive(true)
    }

    var body: some Scene {
        WindowGroup {
            ContentView()
        }
    }
}
