package com.local.landrop

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import fi.iki.elonen.NanoHTTPD
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class FileServer(
    private val context: Context,
    port: Int = 8080,
    private val onLog: (time: String, msg: String) -> Unit,
    private val onTextReceived: (String) -> Unit
) : NanoHTTPD(port) {

    override fun serve(session: IHTTPSession): Response {
        return when {
            session.method == Method.GET && session.uri == "/" -> {
                newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", webHtml)
            }
            session.method == Method.POST && session.uri == "/upload" -> handleFileUpload(session)
            session.method == Method.POST && session.uri == "/text" -> handleTextUpload(session)
            else -> newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not Found")
        }
    }

    private fun currentTime(): String =
        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())

    private fun handleFileUpload(session: IHTTPSession): Response {
        val rawName = session.parameters["name"]?.firstOrNull()
            ?: "file_${System.currentTimeMillis()}"
        val safeName = rawName.replace(Regex("[\\\\/:*?\"<>|]"), "_")
        val contentLength = session.headers["content-length"]?.toLongOrNull() ?: 0L

        if (contentLength <= 0L) {
            return newFixedLengthResponse(Response.Status.BAD_REQUEST, MIME_PLAINTEXT, "Empty file")
        }

        return try {
            saveStreamToDownloads(safeName, contentLength, session.inputStream)
            val time = currentTime()
            onLog(time, "已接收文件: $safeName (${formatSize(contentLength)})")
            newFixedLengthResponse(Response.Status.OK, MIME_PLAINTEXT, time)
        } catch (e: Exception) {
            onLog(currentTime(), "接收失败: ${e.message}")
            newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "Error: ${e.message}")
        }
    }

    private fun handleTextUpload(session: IHTTPSession): Response {
        val contentLength = session.headers["content-length"]?.toIntOrNull() ?: 0
        if (contentLength <= 0) {
            return newFixedLengthResponse(Response.Status.BAD_REQUEST, MIME_PLAINTEXT, "Empty text")
        }
        return try {
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(4096)
            var remaining = contentLength
            while (remaining > 0) {
                val read = session.inputStream.read(buffer, 0, minOf(buffer.size, remaining))
                if (read == -1) break
                out.write(buffer, 0, read)
                remaining -= read
            }
            val text = out.toString("UTF-8")
            val time = currentTime()
            onTextReceived(text)
            onLog(time, "已接收文本 (${text.length} 字)")
            newFixedLengthResponse(Response.Status.OK, MIME_PLAINTEXT, time)
        } catch (e: Exception) {
            newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "Error: ${e.message}")
        }
    }

    private fun saveStreamToDownloads(fileName: String, contentLength: Long, input: InputStream) {
        val outputStream: OutputStream = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("无法创建下载文件")
            context.contentResolver.openOutputStream(uri)
                ?: throw IllegalStateException("无法打开输出流")
        } else {
            @Suppress("DEPRECATION")
            val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (!dir.exists()) dir.mkdirs()
            FileOutputStream(File(dir, fileName))
        }

        outputStream.use { out ->
            val buffer = ByteArray(16 * 1024)
            var remaining = contentLength
            while (remaining > 0) {
                val read = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                if (read == -1) break
                out.write(buffer, 0, read)
                remaining -= read
            }
            out.flush()
        }
    }

    private fun formatSize(bytes: Long): String = when {
        bytes < 1024 -> "${bytes}B"
        bytes < 1024 * 1024 -> String.format("%.1fKB", bytes / 1024.0)
        else -> String.format("%.2fMB", bytes / (1024.0 * 1024.0))
    }

    private val webHtml = """
<!DOCTYPE html>
<html lang="zh-CN">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title>LanDrop - 发送到安卓测试机</title>
  <style>
    :root {
      color-scheme: light;
      --primary: #e11d48;
      --pink: #ff8fb8;
      --gradient: linear-gradient(120deg, var(--primary), #ff9bc0);
      --bg: #fafafa;
      --card: #ffffff;
      --fg: #09090b;
      --muted: #f4f4f5;
      --muted-fg: #71717a;
      --border: #e4e4e7;
      --ring: #e11d48;
      --danger: #e11d48;
      --danger-text: #b91c1c;
      --success: #059669;
      --card-shadow: 0 40px 70px -35px color-mix(in oklab, var(--primary) 55%, transparent);
      --row-shadow: 0 6px 16px -8px rgba(0, 0, 0, 0.22);

      /* 输入框（参考 u456 风格）变量 */
      --ux-surface: #ffffff;
      --ux-surface-2: #f5f3ef;
      --ux-ink: #16151b;
      --ux-ink-3: #8e8a97;
      --ux-line-2: rgba(22, 21, 27, 0.16);
      --ux-accent: #e11d48;
      --ux-accent-soft: rgba(225, 29, 72, 0.12);
      --ux-shadow: rgba(40, 30, 80, 0.12);
      --ux-shadow-strong: rgba(40, 30, 80, 0.24);
      --ux-ease: cubic-bezier(0.2, 0.8, 0.2, 1);
    }

    [data-mode="dark"] {
      color-scheme: dark;
      --primary: #fb7185;
      --bg: #09090b;
      --card: #121216;
      --fg: #fafafa;
      --muted: #1e1e24;
      --muted-fg: #a1a1aa;
      --border: #27272a;
      --ring: #fb7185;
      --danger: #f43f5e;
      --danger-text: #fca5a5;
      --success: #34d399;
      --row-shadow: 0 6px 16px -8px rgba(0, 0, 0, 0.6);

      --ux-surface: #18181f;
      --ux-surface-2: #1f1f29;
      --ux-ink: #f4f0e8;
      --ux-ink-3: rgba(244, 240, 232, 0.42);
      --ux-line-2: rgba(255, 255, 255, 0.15);
      --ux-accent: #fb7185;
      --ux-accent-soft: rgba(251, 113, 133, 0.16);
      --ux-shadow: rgba(0, 0, 0, 0.42);
      --ux-shadow-strong: rgba(0, 0, 0, 0.68);
    }

    * {
      box-sizing: border-box;
      margin: 0;
      padding: 0;
    }

    body {
      min-height: 100vh;
      display: grid;
      place-items: center;
      padding: 28px 20px 44px;
      background: var(--bg);
      color: var(--fg);
      font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, "PingFang SC", "Microsoft YaHei", sans-serif;
      -webkit-font-smoothing: antialiased;
      transition: background 0.25s ease, color 0.25s ease;
      overflow-x: hidden;
    }

    .theme-toggle {
      position: fixed;
      top: 16px;
      right: 16px;
      width: 36px;
      height: 36px;
      border-radius: 10px;
      border: 1px solid var(--border);
      background: var(--card);
      color: var(--muted-fg);
      display: grid;
      place-items: center;
      cursor: pointer;
      z-index: 30;
      transition: color 0.2s, border-color 0.2s, transform 0.15s;
    }
    .theme-toggle:hover {
      color: var(--fg);
      border-color: var(--primary);
    }
    .theme-toggle:active {
      transform: scale(0.94);
    }

    /* 全屏拖拽提示遮罩 */
    .global-drag-mask {
      pointer-events: none;
      position: fixed;
      inset: 12px;
      border-radius: 24px;
      border: 2px dashed var(--primary);
      background: color-mix(in oklab, var(--primary) 8%, transparent);
      backdrop-filter: blur(2px);
      z-index: 50;
      display: flex;
      align-items: flex-end;
      justify-content: center;
      padding-bottom: 28px;
      opacity: 0;
      transition: opacity 0.2s ease;
    }
    .global-drag-mask.active {
      opacity: 1;
    }
    .global-drag-pill {
      background: var(--card);
      color: var(--primary);
      border: 1px solid color-mix(in oklab, var(--primary) 40%, transparent);
      padding: 10px 20px;
      border-radius: 999px;
      font-size: 13px;
      font-weight: 600;
      box-shadow: 0 12px 28px -8px color-mix(in oklab, var(--primary) 45%, transparent);
    }

    .stage {
      width: 100%;
      max-width: 480px;
      display: flex;
      flex-direction: column;
      align-items: center;
      gap: 20px;
    }

    .wrapper {
      position: relative;
      width: 100%;
      perspective: 1100px;
    }

    /* 外围呼吸光晕 */
    .ambient-glow {
      pointer-events: none;
      position: absolute;
      inset: -12px;
      border-radius: 32px;
      background: conic-gradient(from 40deg, var(--primary), #ff9bc0, #8b8fa3, var(--primary));
      filter: blur(40px);
      opacity: 0.22;
      animation: breathe 6s ease-in-out infinite;
      transition: opacity 0.3s ease;
    }
    .wrapper.is-over .ambient-glow {
      animation: none;
      opacity: 0.6;
    }

    @keyframes breathe {
      0%, 100% { opacity: 0.15; }
      50% { opacity: 0.35; }
    }

    /* 主卡片 */
    .card {
      position: relative;
      border-radius: 16px;
      border: 1px solid var(--border);
      background: var(--card);
      padding: 20px;
      color: var(--fg);
      box-shadow: var(--card-shadow);
      transform-style: preserve-3d;
      will-change: transform;
      opacity: 0;
      transform: translateY(24px);
    }

    .pointer-glow {
      pointer-events: none;
      position: absolute;
      inset: 0;
      border-radius: 16px;
      background: radial-gradient(
        260px circle at var(--px, -300px) var(--py, -300px),
        color-mix(in oklab, var(--primary) 16%, transparent),
        transparent 70%
      );
    }

    .card-header {
      position: relative;
      display: flex;
      align-items: baseline;
      justify-content: space-between;
      transform: translateZ(20px);
    }

    .card-title {
      font-size: 17px;
      font-weight: 600;
      letter-spacing: -0.02em;
    }

    .card-count {
      font-size: 12px;
      font-variant-numeric: tabular-nums;
      color: var(--muted-fg);
    }

    /* 拖拽投放区 */
    .drop-zone {
      position: relative;
      margin-top: 16px;
      width: 100%;
      min-height: 148px;
      display: grid;
      place-items: center;
      overflow: hidden;
      border: 2px dashed var(--border);
      border-radius: 18px;
      background: color-mix(in oklab, var(--muted) 50%, transparent);
      padding: 24px 16px;
      text-align: center;
      color: inherit;
      cursor: pointer;
      outline: none;
      transform: translateZ(14px) scale(1);
      transition:
        border-color 0.2s ease,
        background-color 0.2s ease,
        border-radius 0.38s cubic-bezier(0.34, 1.56, 0.64, 1),
        transform 0.35s cubic-bezier(0.34, 1.56, 0.64, 1);
    }

    .drop-zone:hover {
      border-color: color-mix(in oklab, var(--primary) 60%, transparent);
      transform: translateZ(14px) scale(1.015);
    }
    .drop-zone:active {
      transform: translateZ(14px) scale(0.97);
    }
    .drop-zone:focus-visible {
      outline: 2px solid var(--ring);
      outline-offset: 2px;
    }

    .wrapper.is-over .drop-zone {
      border-color: var(--primary);
      background: color-mix(in oklab, var(--primary) 10%, transparent);
      border-radius: 36px;
      transform: translateZ(14px) scale(1.04);
    }

    /* 涟漪动画 */
    .ripple {
      pointer-events: none;
      position: absolute;
      left: 50%;
      top: 50%;
      width: 96px;
      height: 96px;
      border-radius: 999px;
      border: 1px solid color-mix(in oklab, var(--primary) 40%, transparent);
      transform: translate(-50%, -50%) scale(0.5);
      opacity: 0;
      animation: ripple-idle 3s ease-out infinite;
    }
    .ripple:nth-child(2) { animation-delay: 1s; }
    .ripple:nth-child(3) { animation-delay: 2s; }

    .wrapper.is-over .ripple {
      animation-name: ripple-over;
      animation-duration: 1.1s;
    }
    .wrapper.is-over .ripple:nth-child(2) { animation-delay: 0.35s; }
    .wrapper.is-over .ripple:nth-child(3) { animation-delay: 0.7s; }

    @keyframes ripple-idle {
      0% { transform: translate(-50%, -50%) scale(0.5); opacity: 0.25; }
      100% { transform: translate(-50%, -50%) scale(1.8); opacity: 0; }
    }
    @keyframes ripple-over {
      0% { transform: translate(-50%, -50%) scale(0.6); opacity: 0.7; }
      100% { transform: translate(-50%, -50%) scale(2.6); opacity: 0; }
    }

    .drop-content {
      position: relative;
      display: flex;
      flex-direction: column;
      align-items: center;
      gap: 8px;
      pointer-events: none;
    }

    .upload-badge {
      width: 48px;
      height: 48px;
      border-radius: 16px;
      display: grid;
      place-items: center;
      color: #fff;
      background: var(--gradient);
      box-shadow: 0 10px 24px -8px color-mix(in oklab, var(--primary) 80%, transparent);
      animation: float-idle 2.4s ease-in-out infinite;
    }
    .wrapper.is-over .upload-badge {
      animation: float-over 0.7s ease-in-out infinite;
    }

    @keyframes float-idle {
      0%, 100% { transform: translateY(0); }
      50% { transform: translateY(-4px); }
    }
    @keyframes float-over {
      0%, 100% { transform: translateY(0); }
      50% { transform: translateY(-8px); }
    }

    .drop-label {
      font-size: 14px;
      font-weight: 500;
    }
    .drop-hint {
      font-size: 12px;
      color: var(--muted-fg);
    }

    /* 总进度条 */
    .total-bar-wrap {
      position: relative;
      margin-top: 12px;
      height: 6px;
      border-radius: 999px;
      background: var(--muted);
      overflow: hidden;
      display: none;
    }
    .total-bar-wrap.visible {
      display: block;
    }
    .total-bar-fill {
      height: 100%;
      width: 0%;
      border-radius: 999px;
      background: var(--gradient);
      transition: width 0.25s cubic-bezier(0.22, 1, 0.36, 1);
    }

    /* 文件列表 */
    .file-list {
      position: relative;
      margin-top: 12px;
      display: flex;
      flex-direction: column;
      gap: 8px;
      list-style: none;
      transform: translateZ(10px);
    }

    .file-row {
      position: relative;
      display: flex;
      align-items: center;
      gap: 12px;
      padding: 12px;
      border-radius: 12px;
      border: 1px solid var(--border);
      background: var(--bg);
      box-shadow: var(--row-shadow);
      cursor: grab;
      user-select: none;
      touch-action: none;
      will-change: transform, opacity;
      transition: border-color 0.25s ease, box-shadow 0.2s ease;
    }
    .file-row:active {
      cursor: grabbing;
    }
    .file-row.is-done {
      border-color: color-mix(in oklab, var(--primary) 50%, transparent);
    }
    .file-row.is-error {
      border-color: color-mix(in oklab, var(--danger) 60%, transparent);
    }
    .file-row.is-dragging {
      z-index: 20 !important;
      box-shadow: 0 24px 40px rgba(0, 0, 0, 0.3);
    }

    .file-icon-box {
      width: 40px;
      height: 40px;
      flex-shrink: 0;
      border-radius: 8px;
      background: var(--muted);
      color: var(--primary);
      display: grid;
      place-items: center;
    }

    .file-meta {
      min-width: 0;
      flex: 1;
    }
    .file-name {
      display: block;
      font-size: 14px;
      font-weight: 500;
      white-space: nowrap;
      overflow: hidden;
      text-overflow: ellipsis;
    }
    .file-sub {
      display: block;
      font-size: 12px;
      color: var(--muted-fg);
      margin-top: 2px;
    }
    .file-row.is-error .file-sub {
      color: var(--danger-text);
    }

    /* 环形进度 */
    .ring-wrap {
      position: relative;
      width: 44px;
      height: 44px;
      flex-shrink: 0;
      display: grid;
      place-items: center;
    }
    .ring-svg {
      position: absolute;
      inset: 0;
      width: 100%;
      height: 100%;
      transform: rotate(-90deg);
    }
    .ring-track {
      fill: none;
      stroke: var(--border);
      stroke-width: 3;
    }
    .ring-progress {
      fill: none;
      stroke: var(--primary);
      stroke-width: 3;
      stroke-linecap: round;
      transition: stroke 0.2s ease;
    }
    .file-row.is-error .ring-progress {
      stroke: var(--danger);
    }
    .ring-text {
      position: relative;
      font-size: 11px;
      font-weight: 600;
      font-variant-numeric: tabular-nums;
    }
    .ring-error {
      position: relative;
      font-size: 14px;
      font-weight: 700;
      color: var(--danger-text);
    }
    .ring-check {
      position: relative;
      width: 20px;
      height: 20px;
      color: var(--primary);
    }
    .ring-check path {
      stroke-dasharray: 24;
      stroke-dashoffset: 24;
      animation: draw-check 0.4s 0.1s ease forwards;
    }
    @keyframes draw-check {
      to { stroke-dashoffset: 0; }
    }

    .icon-btn {
      width: 36px;
      height: 36px;
      flex-shrink: 0;
      border: none;
      border-radius: 8px;
      background: transparent;
      color: var(--muted-fg);
      display: grid;
      place-items: center;
      cursor: pointer;
      outline: none;
      transition: background-color 0.15s, color 0.15s, transform 0.2s;
    }
    .icon-btn:hover {
      background: var(--muted);
      color: var(--fg);
    }
    .icon-btn:focus-visible {
      outline: 2px solid var(--ring);
    }
    .icon-btn.retry-btn {
      color: var(--primary);
      animation: pop-retry 0.3s cubic-bezier(0.34, 1.56, 0.64, 1);
    }
    @keyframes pop-retry {
      0% { transform: scale(0) rotate(-35deg); }
      100% { transform: scale(1) rotate(0deg); }
    }

    /* 粒子爆炸 */
    .burst {
      pointer-events: none;
      position: absolute;
      right: 16px;
      top: 50%;
      z-index: 10;
    }
    .burst-dot {
      position: absolute;
      width: 8px;
      height: 8px;
      margin: -4px 0 0 -4px;
      border-radius: 999px;
      box-shadow: 0 0 10px var(--pink);
      animation: burst-fly 0.8s cubic-bezier(0.16, 1, 0.3, 1) forwards;
    }
    @keyframes burst-fly {
      0% { transform: translate(0, 0) scale(1); opacity: 1; }
      100% { transform: translate(var(--tx), var(--ty)) scale(0.2); opacity: 0; }
    }

    /* 发送文本区域（参考第二个 HTML u456 输入框风格，适配全宽） */
    .text-section {
      width: 100%;
      display: flex;
      flex-direction: column;
      gap: 10px;
    }
    .text-section-head {
      display: flex;
      align-items: center;
      justify-content: space-between;
      padding: 0 4px;
    }
    .text-section-title {
      font-size: 14px;
      font-weight: 600;
      color: var(--fg);
    }
    .text-status {
      font-size: 12px;
      font-variant-numeric: tabular-nums;
      color: var(--success);
    }
    .text-status.is-err {
      color: var(--danger-text);
    }

    .u456-box {
      position: relative;
      width: 100%;
      padding: 15px 17px 14px;
      border-radius: 18px;
      background: var(--ux-surface);
      box-shadow:
        0 0 0 1px var(--ux-line-2),
        0 16px 34px -20px var(--ux-shadow-strong),
        0 2px 6px -3px var(--ux-shadow);
      cursor: text;
      transition: box-shadow 0.2s var(--ux-ease), background 0.25s ease;
    }
    .u456-box:focus-within {
      box-shadow:
        0 0 0 1.5px var(--ux-accent),
        0 0 0 5px var(--ux-accent-soft),
        0 16px 34px -20px var(--ux-shadow-strong);
    }
    .u456-ta {
      display: block;
      width: 100%;
      min-height: 76px;
      max-height: 220px;
      margin: 0;
      padding: 0;
      border: 0;
      resize: none;
      background: none;
      outline: none;
      font: inherit;
      font-size: 15px;
      font-weight: 400;
      line-height: 24px;
      letter-spacing: -0.01em;
      color: var(--ux-ink);
      caret-color: var(--ux-accent);
      overflow-y: auto;
    }
    .u456-ta::placeholder {
      color: var(--ux-ink-3);
      opacity: 1;
    }
    .u456-footer {
      display: none;
      align-items: center;
      justify-content: flex-end;
      margin-top: 10px;
      padding-top: 10px;
      border-top: 1px solid var(--border);
    }
    .u456-footer.visible {
      display: flex;
    }
    .send-text-btn {
      border: none;
      border-radius: 10px;
      padding: 8px 16px;
      font-size: 13px;
      font-weight: 600;
      color: #fff;
      background: var(--gradient);
      cursor: pointer;
      box-shadow: 0 8px 18px -6px color-mix(in oklab, var(--primary) 75%, transparent);
      transition: transform 0.15s ease, opacity 0.15s ease;
    }
    .send-text-btn:hover {
      opacity: 0.94;
    }
    .send-text-btn:active {
      transform: scale(0.96);
    }

    @media (prefers-reduced-motion: reduce) {
      .ambient-glow, .ripple, .upload-badge, .ring-check path, .burst-dot {
        animation: none !important;
      }
      .ring-check path {
        stroke-dashoffset: 0;
      }
      .pointer-glow {
        display: none;
      }
    }
  </style>
</head>
<body>
  <button class="theme-toggle" id="themeToggle" type="button" aria-label="切换深浅主题" title="切换深浅主题">
    <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
      <circle cx="12" cy="12" r="4"></circle>
      <path d="M12 2v2M12 20v2M4.93 4.93l1.41 1.41M17.66 17.66l1.41 1.41M2 12h2M20 12h2M6.34 17.66l-1.41 1.41M19.07 4.93l-1.41 1.41"></path>
    </svg>
  </button>

  <div class="global-drag-mask" id="globalDragMask" aria-hidden="true">
    <div class="global-drag-pill">松开鼠标，立即发送文件到手机</div>
  </div>

  <main class="stage">
    <div class="wrapper" id="wrapper">
      <div class="ambient-glow" aria-hidden="true"></div>

      <section class="card" id="card" aria-label="发送文件到手机">
        <div class="pointer-glow" id="pointerGlow" aria-hidden="true"></div>

        <header class="card-header">
          <h2 class="card-title">发送文件到手机</h2>
          <p class="card-count" id="countText" aria-live="polite">保存至 Download 目录</p>
        </header>

        <button type="button" class="drop-zone" id="dropZone" aria-label="选择或拖拽文件发送">
          <span class="ripple" aria-hidden="true"></span>
          <span class="ripple" aria-hidden="true"></span>
          <span class="ripple" aria-hidden="true"></span>
          <span class="drop-content">
            <span class="upload-badge" aria-hidden="true">
              <svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
                <path d="M4 14.899A7 7 0 1 1 15.71 8h1.79a4.5 4.5 0 0 1 2.5 8.242"></path>
                <path d="M12 12v9"></path>
                <path d="m16 16-4-4-4 4"></path>
              </svg>
            </span>
            <span class="drop-label" id="dropLabel">拖拽文件到网页任意位置</span>
            <span class="drop-hint">或点击此处选择文件（支持多选）</span>
          </span>
        </button>

        <input id="fileInput" type="file" multiple hidden />

        <div class="total-bar-wrap" id="totalBarWrap" role="progressbar" aria-label="总传输进度" aria-valuemin="0" aria-valuemax="100" aria-valuenow="0">
          <div class="total-bar-fill" id="totalBarFill"></div>
        </div>

        <ul class="file-list" id="fileList"></ul>
      </section>
    </div>

    <section class="text-section" aria-label="发送文本到手机">
      <div class="text-section-head">
        <span class="text-section-title">发送文本 / 链接</span>
        <span class="text-status" id="textStatus"></span>
      </div>
      <div class="u456-box" id="textBox">
        <textarea class="u456-ta" id="textInput" rows="3" placeholder="输入任意内容后发送" spellcheck="false" autocomplete="off"></textarea>
        <div class="u456-footer" id="textFooter">
          <button type="button" class="send-text-btn" id="sendTextBtn">发送到手机</button>
        </div>
      </div>
    </section>
  </main>

  <script>
    (function () {
      var RING_R = 14;
      var RING_C = 2 * Math.PI * RING_R;
      var reduceMotion = window.matchMedia("(prefers-reduced-motion: reduce)").matches;

      var wrapper = document.getElementById("wrapper");
      var card = document.getElementById("card");
      var dropZone = document.getElementById("dropZone");
      var dropLabel = document.getElementById("dropLabel");
      var fileInput = document.getElementById("fileInput");
      var countText = document.getElementById("countText");
      var totalBarWrap = document.getElementById("totalBarWrap");
      var totalBarFill = document.getElementById("totalBarFill");
      var fileList = document.getElementById("fileList");
      var themeToggle = document.getElementById("themeToggle");
      var globalDragMask = document.getElementById("globalDragMask");

      var textBox = document.getElementById("textBox");
      var textInput = document.getElementById("textInput");
      var textFooter = document.getElementById("textFooter");
      var sendTextBtn = document.getElementById("sendTextBtn");
      var textStatus = document.getElementById("textStatus");

      // 深浅主题切换
      if (window.matchMedia("(prefers-color-scheme: dark)").matches) {
        document.documentElement.setAttribute("data-mode", "dark");
      }
      themeToggle.addEventListener("click", function () {
        var isDark = document.documentElement.getAttribute("data-mode") === "dark";
        document.documentElement.setAttribute("data-mode", isDark ? "light" : "dark");
      });

      // 输入框交互（点击容器聚焦 + 自动增高 + 空内容隐藏按钮）
      function syncTextUi() {
        var hasText = textInput.value.trim().length > 0;
        textFooter.classList.toggle("visible", hasText);
        textInput.style.height = "auto";
        var nextH = Math.max(76, Math.min(textInput.scrollHeight, 220));
        textInput.style.height = nextH + "px";
      }
      textInput.addEventListener("input", syncTextUi);
      textBox.addEventListener("mousedown", function (e) {
        if (e.target === textBox) {
          e.preventDefault();
          textInput.focus({ preventScroll: true });
        }
      });

      function doSendText() {
        var text = textInput.value.trim();
        if (!text) return;
        sendTextBtn.disabled = true;
        fetch("/text", { method: "POST", body: text })
          .then(function (r) {
            return r.text().then(function (body) { return { ok: r.ok, body: body }; });
          })
          .then(function (res) {
            sendTextBtn.disabled = false;
            if (res.ok) {
              var t = (res.body || "").trim();
              textStatus.textContent = t ? ("已发送 [" + t + "]") : "已发送";
              textStatus.className = "text-status";
              textInput.value = "";
              syncTextUi();
            } else {
              textStatus.textContent = "发送失败";
              textStatus.className = "text-status is-err";
            }
          })
          .catch(function () {
            sendTextBtn.disabled = false;
            textStatus.textContent = "连接失败";
            textStatus.className = "text-status is-err";
          });
      }
      sendTextBtn.addEventListener("click", doSendText);

      // 工具函数
      function formatSize(n) {
        if (n < 1024) return n + " B";
        if (n < 1048576) return (n / 1024).toFixed(1) + " KB";
        return (n / 1048576).toFixed(2) + " MB";
      }

      function iconSvg(file) {
        var type = file.type || "";
        var name = file.name || "";
        if (type.indexOf("image/") === 0) {
          return '<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M15 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V7Z"/><path d="M14 2v4a2 2 0 0 0 2 2h4"/><circle cx="10" cy="12" r="2"/><path d="m20 17-1.296-1.296a2.41 2.41 0 0 0-3.408 0L9 22"/></svg>';
        }
        if (type === "application/pdf" || type.indexOf("text/") === 0) {
          return '<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M15 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V7Z"/><path d="M14 2v4a2 2 0 0 0 2 2h4"/><path d="M10 9H8"/><path d="M16 13H8"/><path d="M16 17H8"/></svg>';
        }
        if (/zip|rar|7z|tar|apk/i.test(type + name)) {
          return '<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M10 12v-1"/><path d="M10 18v-2"/><path d="M10 7V6"/><path d="M14 2v4a2 2 0 0 0 2 2h4"/><path d="M15.5 22H18a2 2 0 0 0 2-2V7l-5-5H6a2 2 0 0 0-2 2v16a2 2 0 0 0 .274 1.01"/><circle cx="10" cy="20" r="2"/></svg>';
        }
        return '<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M15 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V7Z"/><path d="M14 2v4a2 2 0 0 0 2 2h4"/></svg>';
      }

      // 二阶弹簧解算器
      function Spring(value, opts) {
        opts = opts || {};
        this.value = value;
        this.target = value;
        this.velocity = 0;
        this.stiffness = opts.stiffness || 140;
        this.damping = opts.damping || 18;
        this.mass = opts.mass || 1;
      }
      Spring.prototype.step = function (dt) {
        if (reduceMotion) {
          this.value = this.target;
          this.velocity = 0;
          return true;
        }
        var force = -this.stiffness * (this.value - this.target);
        var damper = -this.damping * this.velocity;
        var acc = (force + damper) / this.mass;
        this.velocity += acc * dt;
        this.value += this.velocity * dt;
        return Math.abs(this.target - this.value) < 0.01 && Math.abs(this.velocity) < 0.01;
      };

      var cardEntryY = new Spring(reduceMotion ? 0 : 24, { stiffness: 140, damping: 18 });
      var cardEntryOp = new Spring(reduceMotion ? 1 : 0, { stiffness: 140, damping: 18 });
      cardEntryY.target = 0;
      cardEntryOp.target = 1;

      var tiltRx = new Spring(0, { stiffness: 120, damping: 18 });
      var tiltRy = new Spring(0, { stiffness: 120, damping: 18 });

      var rows = [];

      var lastTime = performance.now();
      function tick(now) {
        var dt = Math.min((now - lastTime) / 1000, 0.032);
        lastTime = now;

        cardEntryY.step(dt);
        cardEntryOp.step(dt);
        tiltRx.step(dt);
        tiltRy.step(dt);

        card.style.opacity = Math.min(1, Math.max(0, cardEntryOp.value)).toFixed(3);
        card.style.transform =
          "translateY(" + cardEntryY.value.toFixed(2) + "px) " +
          "rotateX(" + tiltRx.value.toFixed(2) + "deg) " +
          "rotateY(" + tiltRy.value.toFixed(2) + "deg)";

        for (var i = 0; i < rows.length; i++) {
          var r = rows[i];
          if (r.exiting || r.dragging) continue;
          if (r.delay > 0) {
            r.delay -= dt;
            continue;
          }
          r.sX.step(dt);
          r.sY.step(dt);
          r.sRot.step(dt);
          r.sScale.step(dt);
          r.sOp.step(dt);
          r.sRing.step(dt);

          r.el.style.opacity = Math.min(1, Math.max(0, r.sOp.value)).toFixed(3);
          r.el.style.transform =
            "translate3d(" + r.sX.value.toFixed(2) + "px, " + r.sY.value.toFixed(2) + "px, 0) " +
            "rotate(" + r.sRot.value.toFixed(2) + "deg) " +
            "scale(" + r.sScale.value.toFixed(3) + ")";
          r.ringCircle.style.strokeDashoffset = (RING_C * (1 - r.sRing.value / 100)).toFixed(2);
        }

        requestAnimationFrame(tick);
      }
      requestAnimationFrame(tick);

      // 鼠标 3D 倾斜与径向光晕
      card.addEventListener("pointermove", function (e) {
        if (reduceMotion) return;
        var rect = card.getBoundingClientRect();
        var nx = (e.clientX - rect.left) / rect.width;
        var ny = (e.clientY - rect.top) / rect.height;
        tiltRx.target = 3 - ny * 6;
        tiltRy.target = -4 + nx * 8;
        card.style.setProperty("--px", (e.clientX - rect.left).toFixed(1) + "px");
        card.style.setProperty("--py", (e.clientY - rect.top).toFixed(1) + "px");
      });

      card.addEventListener("pointerleave", function () {
        tiltRx.target = 0;
        tiltRy.target = 0;
      });

      // 全网页任意区域拖拽上传
      var dragDepth = 0;
      function setOver(state) {
        wrapper.classList.toggle("is-over", state);
        globalDragMask.classList.toggle("active", state);
        dropLabel.textContent = state ? "松开鼠标即可发送" : "拖拽文件到网页任意位置";
      }

      window.addEventListener("dragenter", function (e) {
        e.preventDefault();
        dragDepth++;
        setOver(true);
      });
      window.addEventListener("dragover", function (e) {
        e.preventDefault();
      });
      window.addEventListener("dragleave", function (e) {
        e.preventDefault();
        dragDepth = Math.max(0, dragDepth - 1);
        if (dragDepth === 0) setOver(false);
      });
      window.addEventListener("drop", function (e) {
        e.preventDefault();
        dragDepth = 0;
        setOver(false);
        if (e.dataTransfer && e.dataTransfer.files && e.dataTransfer.files.length) {
          addFiles(e.dataTransfer.files);
        }
      });

      dropZone.addEventListener("click", function () { fileInput.click(); });
      fileInput.addEventListener("change", function (e) {
        addFiles(e.target.files);
        e.target.value = "";
      });

      function updateSummary() {
        var doneCount = 0;
        var totalSum = 0;
        for (var i = 0; i < rows.length; i++) {
          if (rows[i].status === "done") doneCount++;
          totalSum += rows[i].status === "done" ? 100 : rows[i].progress;
        }
        countText.textContent = rows.length
          ? ("已发送 " + doneCount + " / " + rows.length)
          : "保存至 Download 目录";

        if (rows.length > 1) {
          var total = totalSum / rows.length;
          totalBarWrap.classList.add("visible");
          totalBarWrap.setAttribute("aria-valuenow", String(Math.round(total)));
          totalBarFill.style.width = total.toFixed(1) + "%";
        } else {
          totalBarWrap.classList.remove("visible");
        }
      }

      function triggerBurst(rowEl) {
        if (reduceMotion) return;
        var burst = document.createElement("span");
        burst.className = "burst";
        burst.setAttribute("aria-hidden", "true");
        for (var i = 0; i < 14; i++) {
          var dot = document.createElement("span");
          dot.className = "burst-dot";
          var angle = (i / 14) * Math.PI * 2;
          var radius = 30 + ((i * 17) % 26);
          dot.style.background = i % 2 ? "var(--primary)" : "var(--pink)";
          dot.style.setProperty("--tx", (Math.cos(angle) * radius).toFixed(1) + "px");
          dot.style.setProperty("--ty", (Math.sin(angle) * radius).toFixed(1) + "px");
          burst.appendChild(dot);
        }
        rowEl.appendChild(burst);
        setTimeout(function () { burst.remove(); }, 850);
      }

      function renderRowStatus(row) {
        row.el.classList.toggle("is-done", row.status === "done");
        row.el.classList.toggle("is-error", row.status === "error");

        if (row.status === "error") {
          row.subEl.textContent = row.errorMsg || "发送失败，点击右侧重试";
          row.ringCenter.innerHTML = '<span class="ring-error">!</span>';
          row.retryBtn.style.display = "grid";
        } else if (row.status === "done") {
          var timeTag = row.sentTime ? (" [" + row.sentTime + "]") : "";
          row.subEl.textContent = formatSize(row.file.size) + " · 已发送" + timeTag;
          row.ringCenter.innerHTML =
            '<svg viewBox="0 0 24 24" class="ring-check" fill="none" stroke="currentColor" stroke-width="3" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">' +
            '<path d="M5 12.5l4.5 4.5L19 7.5"></path></svg>';
          row.retryBtn.style.display = "none";
          row.sRing.target = 100;
        } else {
          row.subEl.textContent = formatSize(row.file.size) + " · 发送中";
          row.ringCenter.innerHTML = '<span class="ring-text">' + Math.round(row.progress) + '</span>';
          row.retryBtn.style.display = "none";
          row.sRing.target = row.progress;
        }
        updateSummary();
      }

      function startUpload(row) {
        if (row.xhr) {
          try { row.xhr.abort(); } catch (e) {}
        }
        row.status = "uploading";
        row.progress = 0;
        row.errorMsg = "";
        row.sentTime = "";
        row.sRing.target = 0;
        renderRowStatus(row);

        var xhr = new XMLHttpRequest();
        row.xhr = xhr;
        xhr.open("POST", "/upload?name=" + encodeURIComponent(row.file.name), true);
        xhr.setRequestHeader("Content-Type", "application/octet-stream");

        xhr.upload.onprogress = function (e) {
          if (rows.indexOf(row) === -1) return;
          if (e.lengthComputable && e.total > 0) {
            var pct = (e.loaded / e.total) * 100;
            row.progress = Math.max(0, Math.min(100, pct));
            row.sRing.target = row.progress;
            var txt = row.ringCenter.querySelector(".ring-text");
            if (txt) txt.textContent = String(Math.round(row.progress));
            updateSummary();
          }
        };

        xhr.onload = function () {
          row.xhr = null;
          if (rows.indexOf(row) === -1) return;
          if (xhr.status === 200) {
            row.status = "done";
            row.progress = 100;
            row.sentTime = (xhr.responseText || "").trim();
            renderRowStatus(row);
            triggerBurst(row.el);
          } else {
            row.status = "error";
            row.errorMsg = "发送失败，点击右侧重试";
            renderRowStatus(row);
          }
        };

        xhr.onerror = function () {
          row.xhr = null;
          if (rows.indexOf(row) === -1) return;
          row.status = "error";
          row.errorMsg = "网络中断，点击右侧重试";
          renderRowStatus(row);
        };

        xhr.send(row.file);
      }

      function removeRow(row) {
        var idx = rows.indexOf(row);
        if (idx === -1) return;
        if (row.xhr) {
          try { row.xhr.abort(); } catch (e) {}
          row.xhr = null;
        }
        rows.splice(idx, 1);
        row.exiting = true;
        updateSummary();

        if (reduceMotion) {
          row.el.remove();
          return;
        }
        row.el.style.transition = "transform 0.25s ease, opacity 0.25s ease";
        row.el.style.opacity = "0";
        row.el.style.transform = "translate3d(160px, 0, 0) rotate(12deg) scale(0.8)";
        setTimeout(function () { row.el.remove(); }, 260);
      }

      function attachRowInteractions(row) {
        var el = row.el;

        el.addEventListener("pointerenter", function () {
          if (reduceMotion || row.dragging) return;
          row.sX.target = 0;
          row.sRot.target = 0;
          row.sScale.target = 1.02;
          el.style.zIndex = "5";
        });

        el.addEventListener("pointerleave", function () {
          if (reduceMotion || row.dragging) return;
          row.sX.target = row.dx;
          row.sRot.target = row.tilt;
          row.sScale.target = 1;
          el.style.zIndex = "";
        });

        el.addEventListener("pointerdown", function (e) {
          if (e.target.closest("button") || rows.length < 2) return;
          var startY = e.clientY;
          var moved = false;
          var offsetY = 0;

          function onMove(ev) {
            var dy = ev.clientY - startY;
            if (!moved && Math.abs(dy) < 5) return;
            if (!moved) {
              moved = true;
              row.dragging = true;
              el.classList.add("is-dragging");
              el.setPointerCapture(e.pointerId);
            }
            offsetY = dy;
            el.style.transform = "translate3d(0, " + offsetY + "px, 0) rotate(0deg) scale(1.06)";

            var myRect = el.getBoundingClientRect();
            var myMid = myRect.top + myRect.height / 2;
            var myIdx = rows.indexOf(row);

            for (var i = 0; i < rows.length; i++) {
              if (i === myIdx) continue;
              var other = rows[i];
              var oRect = other.el.getBoundingClientRect();
              var oMid = oRect.top + oRect.height / 2;

              if ((i < myIdx && myMid < oMid) || (i > myIdx && myMid > oMid)) {
                var prevTop = el.getBoundingClientRect().top;
                var otherPrevTop = oRect.top;

                rows.splice(myIdx, 1);
                rows.splice(i, 0, row);
                if (i < myIdx) {
                  fileList.insertBefore(el, other.el);
                } else {
                  fileList.insertBefore(el, other.el.nextSibling);
                }

                var newTop = el.getBoundingClientRect().top;
                var delta = prevTop - newTop;
                offsetY += delta;
                el.style.transform = "translate3d(0, " + offsetY + "px, 0) rotate(0deg) scale(1.06)";

                var otherNewTop = other.el.getBoundingClientRect().top;
                var otherDelta = otherPrevTop - otherNewTop;
                other.sY.value += otherDelta;
                break;
              }
            }
          }

          function onUp() {
            window.removeEventListener("pointermove", onMove);
            window.removeEventListener("pointerup", onUp);
            if (!moved) return;
            row.dragging = false;
            el.classList.remove("is-dragging");
            row.sY.value = offsetY;
            row.sY.target = 0;
            row.sX.value = 0;
            row.sX.target = row.dx;
            row.sRot.value = 0;
            row.sRot.target = row.tilt;
            row.sScale.value = 1.06;
            row.sScale.target = 1;
            el.style.zIndex = "";
          }

          window.addEventListener("pointermove", onMove);
          window.addEventListener("pointerup", onUp);
        });
      }

      function addFiles(list) {
        if (!list || !list.length) return;
        var files = Array.from(list);
        var springCfg = { stiffness: 190, damping: 11, mass: 1.05 };

        files.forEach(function (file, i) {
          var tilt = reduceMotion ? 0 : (Math.random() - 0.5) * 3;
          var dx = reduceMotion ? 0 : (Math.random() - 0.5) * 12 + (i % 2 ? 4 : -4);

          var li = document.createElement("li");
          li.className = "file-row";
          li.innerHTML =
            '<span class="file-icon-box" aria-hidden="true">' + iconSvg(file) + '</span>' +
            '<span class="file-meta">' +
              '<span class="file-name"></span>' +
              '<span class="file-sub"></span>' +
            '</span>' +
            '<span class="ring-wrap">' +
              '<svg viewBox="0 0 36 36" class="ring-svg" aria-hidden="true">' +
                '<circle cx="18" cy="18" r="' + RING_R + '" class="ring-track"></circle>' +
                '<circle cx="18" cy="18" r="' + RING_R + '" class="ring-progress" stroke-dasharray="' + RING_C + '" stroke-dashoffset="' + RING_C + '"></circle>' +
              '</svg>' +
              '<span class="ring-center"><span class="ring-text">0</span></span>' +
            '</span>' +
            '<button type="button" class="icon-btn retry-btn" style="display:none" aria-label="重新发送" title="重新发送">' +
              '<svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">' +
                '<path d="M21 12a9 9 0 1 1-9-9c2.52 0 4.93 1 6.74 2.74L21 8"></path>' +
                '<path d="M21 3v5h-5"></path>' +
              '</svg>' +
            '</button>' +
            '<button type="button" class="icon-btn remove-btn" aria-label="删除记录" title="删除此条记录">' +
              '<svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">' +
                '<path d="M18 6 6 18"></path>' +
                '<path d="m6 6 12 12"></path>' +
              '</svg>' +
            '</button>';

          li.querySelector(".file-name").textContent = file.name;
          fileList.insertBefore(li, fileList.firstChild);

          var row = {
            file: file,
            status: "uploading",
            progress: 0,
            sentTime: "",
            errorMsg: "",
            xhr: null,
            tilt: tilt,
            dx: dx,
            el: li,
            subEl: li.querySelector(".file-sub"),
            ringCircle: li.querySelector(".ring-progress"),
            ringCenter: li.querySelector(".ring-center"),
            retryBtn: li.querySelector(".retry-btn"),
            dragging: false,
            exiting: false,
            delay: reduceMotion ? 0 : Math.min(i, 5) * 0.04,
            sX: new Spring(0, springCfg),
            sY: new Spring(reduceMotion ? 0 : -120, springCfg),
            sRot: new Spring(reduceMotion ? 0 : tilt * -6, springCfg),
            sScale: new Spring(reduceMotion ? 1 : 1.18, springCfg),
            sOp: new Spring(reduceMotion ? 1 : 0, { stiffness: 160, damping: 18 }),
            sRing: new Spring(0, { stiffness: 120, damping: 20 })
          };

          row.sX.target = dx;
          row.sY.target = 0;
          row.sRot.target = tilt;
          row.sScale.target = 1;
          row.sOp.target = 1;

          li.querySelector(".remove-btn").addEventListener("click", function () { removeRow(row); });
          row.retryBtn.addEventListener("click", function () { startUpload(row); });
          attachRowInteractions(row);

          rows.unshift(row);
          renderRowStatus(row);
          startUpload(row);
        });
      }
    })();
  </script>
</body>
</html>
    """.trimIndent()
}
