import CryptoKit
import Foundation

// URL-keyed files are immutable. Change the URL to publish new bytes (README).
private let trailers = MediaCache(folder: "trailers", ext: "mp4", limit: 64 << 20)
private let artwork = MediaCache(folder: "artwork", ext: "img", limit: 8 << 20)

enum TrailerCache {
    static func fetch(_ url: URL, onProgress: @escaping @Sendable (Double) -> Void) async -> URL? {
        await trailers.fetch(url, onProgress: onProgress)
    }
}

enum ArtworkCache {
    static func fetch(_ url: URL) async -> URL? {
        await artwork.fetch(url)
    }
}

func pruneDownloadCaches(keeping games: [Game]) async {
    let images = games.flatMap { [$0.art, $0.icon].compactMap { $0 }.compactMap(remoteArtURL) }
    await artwork.prune(keeping: images)
    await trailers.prune(keeping: games.compactMap { $0.video.flatMap(URL.init(string:)) })
}

/// One transfer per file, shared by every view waiting for it.
actor MediaCache {
    private let directory: URL
    private let ext: String
    private let limit: Int64
    private let configuration: URLSessionConfiguration
    private var prepared = false
    private var active: [URL: (download: MediaDownload, task: Task<URL?, Never>)] = [:]

    init(folder: String, ext: String, limit: Int64,
         root: URL = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask)[0],
         configuration: URLSessionConfiguration = .ephemeral) {
        directory = root.appendingPathComponent(folder, isDirectory: true)
        self.ext = ext
        self.limit = limit
        self.configuration = configuration
    }

    private func destination(_ url: URL) -> URL {
        let digest = SHA256.hash(data: Data(url.absoluteString.utf8))
        let key = digest.prefix(8).map { String(format: "%02x", $0) }.joined()
        return directory.appendingPathComponent("\(key).\(ext)")
    }

    // Before the first transfer, every partial in our private directory is abandoned.
    private func prepare() throws {
        let fm = FileManager.default
        try fm.createDirectory(at: directory, withIntermediateDirectories: true)
        guard !prepared else { return }
        for file in try fm.contentsOfDirectory(at: directory, includingPropertiesForKeys: nil)
            where file.pathExtension == "part" {
            try? fm.removeItem(at: file)
        }
        prepared = true
    }

    private func valid(_ file: URL) -> Bool {
        guard let size = try? file.resourceValues(forKeys: [.fileSizeKey]).fileSize else { return false }
        return size > 0 && size <= limit
    }

    func fetch(_ url: URL, onProgress: (@Sendable (Double) -> Void)? = nil) async -> URL? {
        let file = destination(url)
        if let transfer = active[file] {
            if let onProgress { transfer.download.observe(onProgress) }
            return await transfer.task.value
        }
        if valid(file) { return file }
        do { try prepare() } catch { return nil }

        let download = MediaDownload(file: file, limit: limit)
        if let onProgress { download.observe(onProgress) }
        let task = Task { await download.start(url, configuration: configuration) }
        active[file] = (download, task)
        defer { active[file] = nil }
        return await task.value
    }

    func prune(keeping urls: [URL]) {
        let keep = Set(urls.map(destination))
        let fm = FileManager.default
        guard (try? prepare()) != nil,
              let files = try? fm.contentsOfDirectory(at: directory, includingPropertiesForKeys: [.fileSizeKey])
        else { return }
        for file in files where file.pathExtension == ext && active[file] == nil
            && (!keep.contains(file) || !valid(file)) {
            try? fm.removeItem(at: file)
        }
    }
}

/// A serial session delegate checks both the declared and delivered lengths.
/// Only a complete, nonempty file is renamed into the cache.
private final class MediaDownload: NSObject, URLSessionDataDelegate, @unchecked Sendable {
    private let file: URL
    private let partial: URL
    private let limit: Int64
    // Observers may join from the cache actor while the delegate queue writes.
    private let lock = NSLock()
    private var observers: [@Sendable (Double) -> Void] = []
    private var lastPercent = 0
    private var completion: CheckedContinuation<URL?, Never>?
    private var output: FileHandle?
    private var expected: Int64 = -1
    private var received: Int64 = 0

    init(file: URL, limit: Int64) {
        self.file = file
        partial = file.appendingPathExtension("part")
        self.limit = limit
    }

    func observe(_ progress: @escaping @Sendable (Double) -> Void) {
        lock.withLock { observers.append(progress) }
    }

    func start(_ url: URL, configuration: URLSessionConfiguration) async -> URL? {
        await withCheckedContinuation { continuation in
            completion = continuation
            let session = URLSession(configuration: configuration, delegate: self, delegateQueue: nil)
            session.dataTask(with: url).resume()
            session.finishTasksAndInvalidate()
        }
    }

    func urlSession(_ session: URLSession, dataTask: URLSessionDataTask,
                    didReceive response: URLResponse, completionHandler: @escaping (URLSession.ResponseDisposition) -> Void) {
        expected = response.expectedContentLength
        guard (response as? HTTPURLResponse)?.statusCode == 200, expected != 0, expected <= limit,
              FileManager.default.createFile(atPath: partial.path, contents: nil),
              let handle = try? FileHandle(forWritingTo: partial)
        else { completionHandler(.cancel); return }
        output = handle
        completionHandler(.allow)
    }

    func urlSession(_ session: URLSession, dataTask: URLSessionDataTask, didReceive data: Data) {
        received += Int64(data.count)
        guard received <= limit, expected < 0 || received <= expected, let output else {
            dataTask.cancel()
            return
        }
        do { try output.write(contentsOf: data) } catch { dataTask.cancel(); return }
        if expected > 0 {
            let percent = Int(received * 100 / expected)
            guard percent > lastPercent else { return }
            lastPercent = percent
            let listeners = lock.withLock { observers }
            for progress in listeners { progress(Double(received) / Double(expected)) }
        }
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        var result: URL?
        let fm = FileManager.default
        defer {
            if result == nil { try? fm.removeItem(at: partial) }
            completion?.resume(returning: result)
            completion = nil
        }
        do {
            try output?.close()
            guard error == nil, output != nil, received > 0, received <= limit,
                  expected < 0 || received == expected else { return }
            if fm.fileExists(atPath: file.path) { try fm.removeItem(at: file) }
            try fm.moveItem(at: partial, to: file)
            result = file
        } catch { return }
    }
}
