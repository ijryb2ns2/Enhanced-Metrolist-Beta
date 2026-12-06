/*
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

import AVFoundation
import BackgroundTasks
import Combine
import Foundation
#if canImport(FoundationModels)
import FoundationModels
#endif
import MediaPlayer
import Sentry
import Shared
import SwiftUI
import UIKit
import WidgetKit

@main
struct MetrolistApp: App {
    @UIApplicationDelegateAdaptor(AutomaticBackupAppDelegate.self) private var appDelegate

    init() {
        IosCrashRecovery.shared.install()
        NSSetUncaughtExceptionHandler { exception in
            IosCrashRecovery.shared.recordNative(message: "\(exception.name.rawValue): \(exception.reason ?? "")\n\(exception.callStackSymbols.joined(separator: "\n"))")
        }
        configureAppAudioSession()
        IosNowPlayingAnimatedArtworkBridge.shared.register(provider: IosNowPlayingAnimatedArtworkHost())
        OnDeviceAiBridge.shared.register(provider: IosAppleFoundationModelHost())
        IosNowPlayingWidget.shared.register(reloader: WidgetTimelineReloader())
        if #available(iOS 17.0, *) {
            PlaybackControlIntent.handler = { IosNowPlayingWidget.shared.handle(command: $0) }
        }
        if UserDefaults.standard.object(forKey: "iosOnboardingComplete") == nil {
            let existingDatabase = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)
                .first?.appendingPathComponent("metrolist/metrolist.db")
            let isUpgrade = existingDatabase.map { FileManager.default.fileExists(atPath: $0.path) } ?? false
            UserDefaults.standard.set(isUpgrade, forKey: "iosOnboardingComplete")
        }
        if !IosCrashRecovery.shared.hasPendingReport {
            MetrolistPlatform.shared.initialize()
        }
        if UserDefaults.standard.bool(forKey: "sentryEnabled") {
            startSentryReporting()
        }
    }

    var body: some Scene {
        WindowGroup {
            AppHostView()
        }
    }

    private func configureAppAudioSession() {
        do {
            let audioSession = AVAudioSession.sharedInstance()
            try audioSession.setCategory(.playback, mode: .default)
        } catch {
            IosApplicationLogBridgeKt.logIosApplicationError(
                tag: "AudioSession",
                message: "Audio session configuration error: \(error.localizedDescription)"
            )
        }
    }
}

private final class AutomaticBackupAppDelegate: NSObject, UIApplicationDelegate {
    private static let taskIdentifier = "com.metrolist.automatic-backup"
    private let settingsChanged = Notification.Name("com.metrolist.automaticBackupSettingsChanged")

    func application(
        _ application: UIApplication,
        didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil,
    ) -> Bool {
        BGTaskScheduler.shared.register(forTaskWithIdentifier: Self.taskIdentifier, using: nil) { [weak self] task in
            guard let task = task as? BGProcessingTask else {
                task.setTaskCompleted(success: false)
                return
            }
            self?.run(task)
        }
        NotificationCenter.default.addObserver(self, selector: #selector(schedule), name: settingsChanged, object: nil)
        schedule()
        return true
    }

    @objc private func schedule() {
        BGTaskScheduler.shared.cancel(taskRequestWithIdentifier: Self.taskIdentifier)
        guard !IosCrashRecovery.shared.hasPendingReport,
              IosAutomaticBackupBridgeKt.iosAutomaticBackupEnabled() else { return }

        let interval = TimeInterval(IosAutomaticBackupBridgeKt.iosAutomaticBackupIntervalMillis()) / 1000
        let lastSuccess = TimeInterval(IosAutomaticBackupBridgeKt.iosAutomaticBackupLastSuccessEpochMillis()) / 1000
        let request = BGProcessingTaskRequest(identifier: Self.taskIdentifier)
        request.earliestBeginDate = IosAutomaticBackupBridgeKt.iosAutomaticBackupNeedsCleanup()
            ? Date(timeIntervalSinceNow: 5 * 60)
            : Date(timeIntervalSince1970: lastSuccess + interval)
        request.requiresNetworkConnectivity = false
        request.requiresExternalPower = false
        try? BGTaskScheduler.shared.submit(request)
    }

    private func run(_ task: BGProcessingTask) {
        guard !IosCrashRecovery.shared.hasPendingReport else {
            task.setTaskCompleted(success: false)
            return
        }
        let completionLock = NSLock()
        var didComplete = false
        let complete: (Bool) -> Void = { [weak self] succeeded in
            completionLock.lock()
            let shouldComplete = !didComplete
            didComplete = true
            completionLock.unlock()
            guard shouldComplete else { return }
            task.setTaskCompleted(success: succeeded)
            self?.schedule()
        }
        task.expirationHandler = {
            IosAutomaticBackupBridgeKt.cancelIosAutomaticBackup()
            complete(false)
        }
        IosAutomaticBackupBridgeKt.createIosAutomaticBackup { succeeded in
            complete(succeeded.boolValue)
        }
    }
}

private final class WidgetTimelineReloader: NSObject, IosWidgetTimelineReloader {
    func reloadTimelines() {
        WidgetCenter.shared.reloadAllTimelines()
    }
}

private struct AppHostView: View {
    @State private var statusBarHidden = false
    @State private var sentryEnabled = UserDefaults.standard.bool(forKey: "sentryEnabled")

    var body: some View {
        ComposeView()
            .ignoresSafeArea()
            .statusBarHidden(statusBarHidden)
            .onAppear {
                syncSentryConsent()
            }
            .onReceive(NotificationCenter.default.publisher(for: UserDefaults.didChangeNotification).receive(on: RunLoop.main)) { _ in
                syncSentryConsent()
            }
            .onReceive(NotificationCenter.default.publisher(for: Notification.Name("com.metrolist.statusBarVisibilityChanged"))) { notification in
                statusBarHidden = (notification.object as? NSNumber)?.boolValue ?? false
            }
            .onOpenURL { url in
                MainViewControllerKt.handleOpenUrl(url: url.absoluteString)
            }
            .onContinueUserActivity(NSUserActivityTypeBrowsingWeb) { activity in
                guard let url = activity.webpageURL else { return }
                MainViewControllerKt.handleOpenUrl(url: url.absoluteString)
            }
    }

    private func syncSentryConsent() {
        let consent = UserDefaults.standard.bool(forKey: "sentryEnabled")
        guard consent != sentryEnabled else { return }
        sentryEnabled = consent
        if consent {
            startSentryReporting()
        } else {
            SentrySDK.close()
        }
    }
}

private func startSentryReporting() {
    guard IosSentryKt.iosCrashReportingAvailable() else { return }
    SentrySDK.start { options in
        options.dsn = "https://fe4474514a54a507252b26c60e229016@o4511744603193344.ingest.de.sentry.io/4511744608436304"
        options.debug = false
        options.environment = "production"
        options.sendDefaultPii = false
        options.tracesSampleRate = 0.0
        options.failedRequestTargets = [
            try? NSRegularExpression(
                pattern: #"^https://(?:(?:[a-z0-9-]+\.)*metrolist\.cc|metroserverx\.meowery\.eu)(?::443)?(?:[/?#]|$)"#,
                options: .caseInsensitive
            )
        ].compactMap { $0 }
        options.failedRequestStatusCodes = [HttpStatusCodeRange(min: 500, max: 599)]
        options.attachScreenshot = false
        options.attachViewHierarchy = false
        options.releaseName = IosSentryKt.iosSentryRelease()
        options.initialScope = { scope in
            let revision = IosSentryKt.iosSentrySourceRevision()
            if !revision.isEmpty {
                scope.setTag(value: revision, key: "source_revision")
            }
            return scope
        }
        options.beforeBreadcrumb = { breadcrumb in
            redactBreadcrumb(breadcrumb)
            return breadcrumb
        }
        options.beforeSend = { event in
            if event.exceptions?.contains(where: { $0.type == "HTTPClientError" }) == true,
               let status = event.context?["response"]?["status_code"] as? NSNumber,
               LyricsResponseKt.isExpectedLyricsServiceFailure(url: event.request?.url, statusCode: status.int32Value) {
                return nil
            }
            event.user = nil
            if let request = event.request {
                request.url = request.url.map(redactDiagnostic)
                request.queryString = nil
                request.fragment = nil
                request.cookies = nil
                request.headers = nil
            }
            event.message = event.message.map { SentryMessage(formatted: redactDiagnostic($0.formatted)) }
            event.extra = event.extra?.mapValues(redactDiagnosticValue)
            event.exceptions?.forEach { $0.value = $0.value.map(redactDiagnostic) }
            event.threads?.forEach { $0.name = $0.name.map(redactDiagnostic) }
            event.breadcrumbs?.forEach(redactBreadcrumb)
            return event
        }
    }
}

private func redactDiagnostic(_ text: String) -> String {
    DiagnosticRedactionKt.redactDiagnosticText(text: text)
}

private func redactBreadcrumb(_ breadcrumb: Breadcrumb) {
    breadcrumb.message = breadcrumb.message.map(redactDiagnostic)
    breadcrumb.data = breadcrumb.data?
        .filter { $0.key != "http.query" && $0.key != "http.fragment" }
        .mapValues(redactDiagnosticValue)
}

private func redactDiagnosticValue(_ value: Any) -> Any {
    (value as? String).map(redactDiagnostic) ?? value
}

struct ComposeView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController()
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}

private final class IosNowPlayingAnimatedArtworkHost: NSObject, IosNowPlayingAnimatedArtworkProvider {
    var isSupported: Bool {
        if #available(iOS 26.0, *) {
            return !MPNowPlayingInfoCenter.supportedAnimatedArtworkKeys.isEmpty
        }
        return false
    }

    func createEntries(spec: IosNowPlayingAnimatedArtworkSpec, squareFallbackImage: UIImage?) -> [String: Any] {
        guard #available(iOS 26.0, *) else { return [:] }
        let supportedKeys = Set(MPNowPlayingInfoCenter.supportedAnimatedArtworkKeys)
        var entries: [String: Any] = [:]
        if supportedKeys.contains(MPNowPlayingInfoProperty1x1AnimatedArtwork),
           let artworkId = spec.squareArtworkId,
           let videoUrl = spec.squareVideoUrl {
            entries[MPNowPlayingInfoProperty1x1AnimatedArtwork] = makeAnimatedArtwork(
                artworkId: artworkId,
                videoUrl: videoUrl,
                localVideoPath: spec.squareLocalVideoPath,
                previewImageUrl: spec.squarePreviewImageUrl,
                preloadedPreview: spec.squarePreviewImage,
                squareFallback: squareFallbackImage,
                targetAspectRatio: 1.0
            )
        }
        if supportedKeys.contains(MPNowPlayingInfoProperty3x4AnimatedArtwork),
           let artworkId = spec.tallArtworkId,
           let videoUrl = spec.tallVideoUrl {
            entries[MPNowPlayingInfoProperty3x4AnimatedArtwork] = makeAnimatedArtwork(
                artworkId: artworkId,
                videoUrl: videoUrl,
                localVideoPath: spec.tallLocalVideoPath,
                previewImageUrl: spec.tallPreviewImageUrl,
                preloadedPreview: spec.tallPreviewImage,
                squareFallback: nil,
                targetAspectRatio: 3.0 / 4.0
            )
        }
        return entries
    }

    @available(iOS 26.0, *)
    private func makeAnimatedArtwork(
        artworkId: String,
        videoUrl: String,
        localVideoPath: String?,
        previewImageUrl: String?,
        preloadedPreview: UIImage?,
        squareFallback: UIImage?,
        targetAspectRatio: CGFloat
    ) -> MPMediaItemAnimatedArtwork {
        let readyPreview = preloadedPreview.flatMap { Self.normalizedPreviewImage($0, targetAspectRatio: targetAspectRatio) }
        let readyFallback = squareFallback.flatMap { Self.normalizedPreviewImage($0, targetAspectRatio: targetAspectRatio) }
        // Eagerly remux the pre-downloaded fMP4 into a fast-start standard MP4 on disk while in foreground
        // so videoAssetFileURLRequestHandler returns an immediately playable file in <5ms when locked.
        let preparedVideoTask: Task<URL?, Never>? = localVideoPath.flatMap { path -> Task<URL?, Never>? in
            guard !path.isEmpty else { return nil }
            let rawURL = URL(fileURLWithPath: path)
            return Task.detached(priority: .userInitiated) {
                await Self.preparePlayableLockScreenVideo(fileURL: rawURL, targetAspectRatio: targetAspectRatio)
            }
        }
        return MPMediaItemAnimatedArtwork(
            artworkID: artworkId,
            previewImageRequestHandler: { requestedSize, completion in
                let finish = OnceCompletion(completion)
                if let readyPreview {
                    finish.call(readyPreview)
                    return
                }
                if let previewImageUrl {
                    let (width, height) = Self.targetPreviewDimensions(requestedSize: requestedSize, targetAspectRatio: targetAspectRatio)
                    IosNowPlayingAnimatedArtworkKt.fetchIosAnimatedArtworkPreviewImage(
                        url: previewImageUrl,
                        targetWidth: Int32(width),
                        targetHeight: Int32(height)
                    ) { image in
                        if let valid = image.flatMap({ Self.normalizedPreviewImage($0, targetAspectRatio: targetAspectRatio) }) {
                            finish.call(valid)
                        } else if let readyFallback {
                            finish.call(readyFallback)
                        } else {
                            Self.extractVideoPreviewFrame(
                                artworkId: artworkId,
                                videoUrl: videoUrl,
                                localVideoPath: localVideoPath,
                                targetAspectRatio: targetAspectRatio,
                                finish: finish
                            )
                        }
                    }
                    return
                }
                if let readyFallback {
                    finish.call(readyFallback)
                    return
                }
                Self.extractVideoPreviewFrame(
                    artworkId: artworkId,
                    videoUrl: videoUrl,
                    localVideoPath: localVideoPath,
                    targetAspectRatio: targetAspectRatio,
                    finish: finish
                )
            },
            videoAssetFileURLRequestHandler: { _, completion in
                let finish = OnceCompletion(completion)
                if let preparedVideoTask {
                    Task {
                        if let readyURL = await preparedVideoTask.value {
                            finish.call(readyURL)
                            return
                        }
                        Self.fetchAndPrepareVideo(
                            artworkId: artworkId,
                            videoUrl: videoUrl,
                            targetAspectRatio: targetAspectRatio,
                            finish: finish
                        )
                    }
                    return
                }
                Self.fetchAndPrepareVideo(
                    artworkId: artworkId,
                    videoUrl: videoUrl,
                    targetAspectRatio: targetAspectRatio,
                    finish: finish
                )
            }
        )
    }

    @available(iOS 26.0, *)
    private static func fetchAndPrepareVideo(
        artworkId: String,
        videoUrl: String,
        targetAspectRatio: CGFloat,
        finish: OnceCompletion<URL?>
    ) {
        IosNowPlayingAnimatedArtworkKt.fetchIosAnimatedArtworkVideoFilePath(
            artworkId: artworkId,
            sourceUrl: videoUrl
        ) { path in
            guard let path, !path.isEmpty else {
                finish.call(nil)
                return
            }
            let fileURL = URL(fileURLWithPath: path)
            Task {
                let prepared = await Self.preparePlayableLockScreenVideo(fileURL: fileURL, targetAspectRatio: targetAspectRatio)
                finish.call(prepared)
            }
        }
    }

    private static func targetPreviewDimensions(requestedSize: CGSize, targetAspectRatio: CGFloat) -> (Int, Int) {
        let defaultWidth = 1536
        let defaultHeight = targetAspectRatio < 1.0 ? 2048 : 1536
        guard requestedSize.width > 0, requestedSize.height > 0 else {
            return (defaultWidth, defaultHeight)
        }
        let maxSide = min(max(Int(requestedSize.width.rounded()), Int(requestedSize.height.rounded())), 2048)
        if targetAspectRatio < 1.0 {
            let height = max(maxSide, 512)
            let width = max(Int((CGFloat(height) * targetAspectRatio).rounded()), 384)
            return (width, height)
        }
        let side = max(maxSide, 512)
        return (side, side)
    }

    private static func normalizedPreviewImage(_ image: UIImage, targetAspectRatio: CGFloat) -> UIImage? {
        let size = image.size
        guard size.width > 0, size.height > 0 else { return nil }
        let ratio = size.width / size.height
        // iOS 26 SpringBoard enforces a strict aspect ratio (~3% tolerance); center-crop cleanly if >1% off.
        if abs(ratio - targetAspectRatio) <= 0.01 {
            return image
        }
        let targetWidth: CGFloat
        let targetHeight: CGFloat
        if ratio > targetAspectRatio {
            targetHeight = size.height
            targetWidth = (size.height * targetAspectRatio).rounded()
        } else {
            targetWidth = size.width
            targetHeight = (size.width / targetAspectRatio).rounded()
        }
        guard targetWidth > 0, targetHeight > 0 else { return nil }
        let origin = CGPoint(x: (targetWidth - size.width) / 2, y: (targetHeight - size.height) / 2)
        let format = UIGraphicsImageRendererFormat()
        format.scale = image.scale
        format.opaque = true
        return UIGraphicsImageRenderer(size: CGSize(width: targetWidth, height: targetHeight), format: format).image { _ in
            image.draw(at: origin)
        }
    }

    @available(iOS 26.0, *)
    private static func extractVideoPreviewFrame(
        artworkId: String,
        videoUrl: String,
        localVideoPath: String?,
        targetAspectRatio: CGFloat,
        finish: OnceCompletion<UIImage?>
    ) {
        let extractFromPath: (String) -> Void = { path in
            let asset = AVURLAsset(url: URL(fileURLWithPath: path))
            Task {
                let generator = AVAssetImageGenerator(asset: asset)
                generator.appliesPreferredTrackTransform = true
                do {
                    let result = try await generator.image(at: .zero)
                    let image = UIImage(cgImage: result.image)
                    finish.call(Self.normalizedPreviewImage(image, targetAspectRatio: targetAspectRatio))
                } catch {
                    finish.call(nil)
                }
            }
        }
        if let localVideoPath, !localVideoPath.isEmpty, FileManager.default.fileExists(atPath: localVideoPath) {
            extractFromPath(localVideoPath)
            return
        }
        IosNowPlayingAnimatedArtworkKt.fetchIosAnimatedArtworkVideoFilePath(
            artworkId: artworkId,
            sourceUrl: videoUrl
        ) { path in
            guard let path, !path.isEmpty else {
                finish.call(nil)
                return
            }
            extractFromPath(path)
        }
    }

    @available(iOS 26.0, *)
    private static func preparePlayableLockScreenVideo(fileURL: URL, targetAspectRatio: CGFloat) async -> URL? {
        let fm = FileManager.default
        guard fm.fileExists(atPath: fileURL.path) else { return nil }

        // Check if we already remuxed this HLS fMP4 into a fast-start standard MP4 on disk.
        let stdURL = fileURL.deletingPathExtension().appendingPathExtension("std.mp4")
        if fm.fileExists(atPath: stdURL.path),
           let attrs = try? fm.attributesOfItem(atPath: stdURL.path),
           let size = attrs[.size] as? NSNumber,
           size.int64Value > 0 {
            if await matchesVideoAspectRatio(fileURL: stdURL, targetAspectRatio: targetAspectRatio) {
                return stdURL
            }
            try? fm.removeItem(at: stdURL)
        }

        guard await matchesVideoAspectRatio(fileURL: fileURL, targetAspectRatio: targetAspectRatio) else {
            // A Spotify Canvas master is vertical 9:16 and Apple's tall variant is 3:4, but SpringBoard
            // only accepts the slot's own ratio: center-crop and re-encode rather than drop the artwork.
            return await croppedLockScreenVideo(fileURL: fileURL, targetAspectRatio: targetAspectRatio)
        }

        // Passthrough-remux Apple HLS fragmented MP4 (moof/mdat) into a clean fast-start MP4 (moov at front)
        // with zero re-encoding (~30-60ms). SpringBoard's Lock Screen daemon reliably loops fast-start MP4s.
        let asset = AVURLAsset(url: fileURL)
        if let exportSession = AVAssetExportSession(asset: asset, presetName: AVAssetExportPresetPassthrough) {
            let tempURL = fileURL
                .deletingLastPathComponent()
                .appendingPathComponent("\(UUID().uuidString).std.tmp.mp4")
            exportSession.shouldOptimizeForNetworkUse = true
            do {
                try await exportSession.export(to: tempURL, as: .mp4)
                if fm.fileExists(atPath: tempURL.path) {
                    if fm.fileExists(atPath: stdURL.path) {
                        try? fm.removeItem(at: tempURL)
                    } else {
                        try? fm.moveItem(at: tempURL, to: stdURL)
                    }
                    if fm.fileExists(atPath: stdURL.path) {
                        return stdURL
                    }
                }
            } catch {
                try? fm.removeItem(at: tempURL)
            }
        }

        // Fall back to the raw downloaded MP4 if passthrough is unavailable for this asset.
        let playable = (try? await asset.load(.isPlayable)) ?? false
        return playable ? fileURL : nil
    }

    @available(iOS 26.0, *)
    private static func matchesVideoAspectRatio(fileURL: URL, targetAspectRatio: CGFloat) async -> Bool {
        guard FileManager.default.fileExists(atPath: fileURL.path) else { return false }
        let asset = AVURLAsset(url: fileURL)
        do {
            let isPlayable = try await asset.load(.isPlayable)
            guard isPlayable else { return false }
            let tracks = try await asset.loadTracks(withMediaType: .video)
            guard let track = tracks.first else { return false }
            let naturalSize = try await track.load(.naturalSize)
            let transform = try await track.load(.preferredTransform)
            let oriented = naturalSize.applying(transform)
            let width = abs(oriented.width)
            let height = abs(oriented.height)
            guard width > 0, height > 0 else { return false }
            return abs((width / height) - targetAspectRatio) <= 0.06
        } catch {
            return false
        }
    }

    /// Center-crops a video whose aspect ratio differs from the Lock Screen slot and re-encodes it at
    /// the source's native resolution, so the slot shows real pixels instead of a stretched frame.
    /// The output is cached next to the download as `<hash>.<slot>.crop.mp4` and reused while pinned.
    @available(iOS 26.0, *)
    private static func croppedLockScreenVideo(fileURL: URL, targetAspectRatio: CGFloat) async -> URL? {
        let fm = FileManager.default
        guard fm.fileExists(atPath: fileURL.path) else { return nil }
        let slot = targetAspectRatio < 1.0 ? "3x4" : "1x1"
        let cropURL = fileURL.deletingPathExtension().appendingPathExtension("\(slot).crop.mp4")
        if fm.fileExists(atPath: cropURL.path),
           let attrs = try? fm.attributesOfItem(atPath: cropURL.path),
           let size = attrs[.size] as? NSNumber,
           size.int64Value > 0 {
            if await matchesVideoAspectRatio(fileURL: cropURL, targetAspectRatio: targetAspectRatio) {
                return cropURL
            }
            try? fm.removeItem(at: cropURL)
        }

        let asset = AVURLAsset(url: fileURL)
        guard (try? await asset.load(.isPlayable)) == true else { return nil }
        // try? over an async call already yields an optional, so keep .first off that expression:
        // binding it directly would leave a double optional behind.
        let videoTracks = (try? await asset.loadTracks(withMediaType: .video)) ?? []
        guard let sourceTrack = videoTracks.first else { return nil }
        guard let naturalSize = try? await sourceTrack.load(.naturalSize) else { return nil }
        let transform = (try? await sourceTrack.load(.preferredTransform)) ?? .identity
        // Rotated masters would need per-corner math; canvas uploads are upright, so skip anything else.
        guard transform == .identity else { return nil }
        let sourceWidth = abs(naturalSize.width)
        let sourceHeight = abs(naturalSize.height)
        guard sourceWidth > 1, sourceHeight > 1 else { return nil }
        let duration = (try? await asset.load(.duration)) ?? .zero
        guard duration.value > 0 else { return nil }
        let frameRate = (try? await sourceTrack.load(.nominalFrameRate)) ?? 0
        let frameTimescale = frameRate > 1 ? Int32(frameRate.rounded()) : 30

        // Largest even-sized center crop in the slot ratio, kept at the source's own pixel density.
        var cropWidth = sourceWidth
        var cropHeight = sourceHeight
        if (sourceWidth / sourceHeight) > targetAspectRatio {
            cropWidth = (sourceHeight * targetAspectRatio).rounded()
        } else {
            cropHeight = (sourceWidth / targetAspectRatio).rounded()
        }
        cropWidth = max((cropWidth / 2).rounded() * 2, 2)
        cropHeight = max((cropHeight / 2).rounded() * 2, 2)

        let timeRange = CMTimeRange(start: .zero, duration: duration)
        let composition = AVMutableComposition()
        guard let videoTrack = composition.addMutableTrack(
            withMediaType: .video,
            preferredTrackID: kCMPersistentTrackID_Invalid
        ) else { return nil }
        do {
            try videoTrack.insertTimeRange(timeRange, of: sourceTrack, at: .zero)
        } catch {
            return nil
        }
        let audioTracks = (try? await asset.loadTracks(withMediaType: .audio)) ?? []
        if let audioTrack = audioTracks.first,
           let compositionAudio = composition.addMutableTrack(
               withMediaType: .audio,
               preferredTrackID: kCMPersistentTrackID_Invalid
           ) {
            try? compositionAudio.insertTimeRange(timeRange, of: audioTrack, at: .zero)
        }

        let videoComposition = AVMutableVideoComposition()
        videoComposition.renderSize = CGSize(width: cropWidth, height: cropHeight)
        videoComposition.frameDuration = CMTime(value: 1, timescale: frameTimescale)
        let instruction = AVMutableVideoCompositionInstruction()
        instruction.timeRange = CMTimeRange(start: .zero, duration: composition.duration)
        let layerInstruction = AVMutableVideoCompositionLayerInstruction(assetTrack: videoTrack)
        layerInstruction.setTransform(
            CGAffineTransform(
                translationX: -((sourceWidth - cropWidth) / 2),
                y: -((sourceHeight - cropHeight) / 2)
            ),
            at: .zero
        )
        instruction.layerInstructions = [layerInstruction]
        videoComposition.instructions = [instruction]

        guard let exportSession = AVAssetExportSession(
            asset: composition,
            presetName: AVAssetExportPresetHighestQuality
        ) else { return nil }
        exportSession.videoComposition = videoComposition
        // The async export(to:as:) takes the file type; the outputFileType setter is redundant
        // and deprecated as of the iOS 27 SDK.
        exportSession.shouldOptimizeForNetworkUse = true
        let tempURL = fileURL
            .deletingLastPathComponent()
            .appendingPathComponent("\(UUID().uuidString).\(slot).crop.tmp.mp4")
        do {
            try await exportSession.export(to: tempURL, as: .mp4)
        } catch {
            try? fm.removeItem(at: tempURL)
            return nil
        }
        guard fm.fileExists(atPath: tempURL.path) else { return nil }
        if fm.fileExists(atPath: cropURL.path) {
            try? fm.removeItem(at: cropURL.path)
        }
        do {
            try fm.moveItem(at: tempURL, to: cropURL)
        } catch {
            try? fm.removeItem(at: tempURL)
            return nil
        }
        return fm.fileExists(atPath: cropURL.path) ? cropURL : nil
    }
}

private final class OnceCompletion<Value> {
    private let lock = NSLock()
    private var completion: ((Value) -> Void)?

    init(_ completion: @escaping (Value) -> Void) {
        self.completion = completion
    }

    func call(_ value: Value) {
        lock.lock()
        let handler = completion
        completion = nil
        lock.unlock()
        handler?(value)
    }
}

private final class IosAppleFoundationModelHost: NSObject, OnDeviceAiProvider {
    var isAvailable: Bool {
        #if canImport(FoundationModels)
        if #available(iOS 26.0, *) {
            if case .available = SystemLanguageModel.default.availability {
                return true
            }
        }
        #endif
        return false
    }

    var engineName: String {
        "Apple Intelligence"
    }

    func generate(instructions: String, prompt: String, onComplete: @escaping (String?) -> Void) {
        let done = OnceCompletion<String?>(onComplete)
        #if canImport(FoundationModels)
        if #available(iOS 26.0, *) {
            guard case .available = SystemLanguageModel.default.availability else {
                done.call(nil)
                return
            }
            Task.detached(priority: .userInitiated) {
                do {
                    let session = LanguageModelSession(instructions: instructions)
                    let response = try await session.respond(to: prompt)
                    done.call(response.content)
                } catch {
                    done.call(nil)
                }
            }
            return
        }
        #endif
        done.call(nil)
    }
}
