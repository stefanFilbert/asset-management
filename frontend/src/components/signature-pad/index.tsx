import { useEffect, useRef } from 'react'
import { useTranslation } from 'react-i18next'

/**
 * Draw a signature with finger, pen or mouse. Reports a PNG data URL after each stroke, or undefined when cleared.
 * Drawing needs a pointer; the sign page offers a typed name for keyboard and screen-reader users.
 */
export function SignaturePad({ onChange }: { onChange: (png?: string) => void }) {
  const { t } = useTranslation()
  const canvas = useRef<HTMLCanvasElement>(null)
  const drawing = useRef(false)

  useEffect(() => {
    const c = canvas.current!
    // Backing store at device pixels so strokes stay sharp; at most 2× keeps the PNG within the server's 2000 × 1000 limit.
    const scale = Math.min(window.devicePixelRatio || 1, 2)
    c.width = Math.min(c.clientWidth * scale, 2000)
    c.height = Math.min(c.clientHeight * scale, 1000)
    const ctx = c.getContext('2d')!
    ctx.scale(c.width / c.clientWidth, c.height / c.clientHeight)
    ctx.lineWidth = 2.5
    ctx.lineCap = 'round'
    ctx.lineJoin = 'round'
    ctx.strokeStyle = '#0f172a'
  }, [])

  const point = (e: React.PointerEvent<HTMLCanvasElement>) => {
    const r = e.currentTarget.getBoundingClientRect()
    return [e.clientX - r.left, e.clientY - r.top] as const
  }

  return (
    <div>
      <canvas
        ref={canvas}
        role="img"
        aria-label={t('sign.padLabel')}
        className="h-40 w-full max-w-xl touch-none rounded border-2 border-dashed bg-white"
        onPointerDown={(e) => {
          e.currentTarget.setPointerCapture(e.pointerId)
          drawing.current = true
          const ctx = e.currentTarget.getContext('2d')!
          const [x, y] = point(e)
          ctx.beginPath()
          ctx.moveTo(x, y)
          ctx.lineTo(x + 0.1, y + 0.1) // a tap leaves a dot
          ctx.stroke()
        }}
        onPointerMove={(e) => {
          if (!drawing.current) return
          const ctx = e.currentTarget.getContext('2d')!
          const [x, y] = point(e)
          ctx.lineTo(x, y)
          ctx.stroke()
        }}
        onPointerUp={(e) => {
          if (!drawing.current) return
          drawing.current = false
          onChange(e.currentTarget.toDataURL('image/png'))
        }}
      />
      <button
        type="button"
        className="mt-1 text-sm underline"
        onClick={() => {
          const c = canvas.current!
          c.getContext('2d')!.clearRect(0, 0, c.width, c.height)
          onChange(undefined)
        }}
      >
        {t('sign.clear')}
      </button>
    </div>
  )
}
