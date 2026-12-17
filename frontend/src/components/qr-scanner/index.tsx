import { useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'

type Detector = { detect: (source: HTMLVideoElement) => Promise<{ rawValue: string }[]> }

declare global {
  interface Window {
    BarcodeDetector?: { new (options: { formats: string[] }): Detector; getSupportedFormats(): Promise<string[]> }
  }
}

/** The same code read again within this time is ignored, so one label does not give a burst of results. */
const REPEAT_MS = 2500

/**
 * Back-camera QR reader. Uses the browser's BarcodeDetector where there is one (Chrome on Android) and loads ZXing
 * only where there is not (Safari on iOS), so most phones never download it. Camera access needs HTTPS.
 */
export function QrScanner({ onResult, paused = false }: { onResult: (text: string) => void; paused?: boolean }) {
  const { t } = useTranslation()
  const video = useRef<HTMLVideoElement>(null)
  const callback = useRef(onResult)
  const [error, setError] = useState<'denied' | 'unavailable'>()

  useEffect(() => {
    callback.current = onResult
  }, [onResult])

  useEffect(() => {
    if (paused) return
    let stopped = false
    let stream: MediaStream | undefined
    let stopDecoder: (() => void) | undefined
    let last = { text: '', at: 0 }
    const emit = (text: string) => {
      const now = Date.now()
      if (text === last.text && now - last.at < REPEAT_MS) return
      last = { text, at: now }
      callback.current(text)
    }

    void (async () => {
      try {
        if (!navigator.mediaDevices?.getUserMedia) throw new DOMException('No camera API', 'NotFoundError')
        stream = await navigator.mediaDevices.getUserMedia({ video: { facingMode: { ideal: 'environment' } }, audio: false })
        if (stopped || !video.current) return
        video.current.srcObject = stream
        await video.current.play()
        stopDecoder = await startDecoder(video.current, emit)
        if (stopped) stopDecoder()
      }
      catch (e) {
        if (!stopped) setError(e instanceof DOMException && e.name === 'NotAllowedError' ? 'denied' : 'unavailable')
      }
    })()

    return () => {
      stopped = true
      stopDecoder?.()
      stream?.getTracks().forEach((track) => track.stop())
    }
  }, [paused])

  if (error) {
    return <p role="alert" className="rounded bg-amber-50 p-3 text-sm text-amber-900">{t(`scanner.${error}`)}</p>
  }
  return (
    <div className="relative aspect-square w-full overflow-hidden rounded bg-black">
      <video ref={video} playsInline muted className="h-full w-full object-cover" aria-label={t('scanner.camera')} />
      <div className="pointer-events-none absolute inset-[15%] rounded-lg border-2 border-white/80" />
    </div>
  )
}

/** Starts decoding frames; returns how to stop. */
async function startDecoder(el: HTMLVideoElement, emit: (text: string) => void): Promise<() => void> {
  const Native = window.BarcodeDetector
  if (Native && (await Native.getSupportedFormats()).includes('qr_code')) {
    const detector = new Native({ formats: ['qr_code'] })
    let timer = 0
    let active = true
    const tick = async () => {
      if (!active) return
      try {
        const [code] = await detector.detect(el)
        if (code?.rawValue) emit(code.rawValue)
      }
      catch {
        // a frame that cannot be read yet; try the next one
      }
      if (active) timer = window.setTimeout(tick, 200)
    }
    void tick()
    return () => {
      active = false
      window.clearTimeout(timer)
    }
  }
  const { BrowserQRCodeReader } = await import('@zxing/browser')
  const controls = await new BrowserQRCodeReader(undefined, { delayBetweenScanAttempts: 200 })
    .decodeFromVideoElement(el, (result) => {
      if (result) emit(result.getText())
    })
  return () => controls.stop()
}
