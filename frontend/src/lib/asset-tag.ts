/**
 * The asset tag in what a camera read from a label. Labels encode `https://<host>/a/<tag>` (FR-QR-01); a bare tag,
 * typed or from an older label, is taken as it is. Empty when nothing usable was read.
 */
export function tagFromQr(text: string): string {
  const raw = text.trim()
  const match = /\/a\/([^/?#\s]+)\/?(?:[?#].*)?$/.exec(raw)
  if (match) {
    try {
      return decodeURIComponent(match[1]).trim()
    }
    catch {
      return match[1].trim()
    }
  }
  return /^[\w.-]{1,64}$/.test(raw) ? raw : ''
}
