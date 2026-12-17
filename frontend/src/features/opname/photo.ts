/**
 * A phone photo made small enough to queue and send (the API takes about 1 MB): longest side at most 1280 px, JPEG.
 * Falls back to the original file if the browser cannot decode it.
 */
export async function shrinkPhoto(file: File, maxSide = 1280, quality = 0.7): Promise<Blob> {
  const url = URL.createObjectURL(file)
  try {
    const img = new Image()
    img.src = url
    await img.decode()
    const scale = Math.min(1, maxSide / Math.max(img.naturalWidth, img.naturalHeight))
    const canvas = document.createElement('canvas')
    canvas.width = Math.round(img.naturalWidth * scale)
    canvas.height = Math.round(img.naturalHeight * scale)
    canvas.getContext('2d')?.drawImage(img, 0, 0, canvas.width, canvas.height)
    const blob = await new Promise<Blob | null>((resolve) => canvas.toBlob(resolve, 'image/jpeg', quality))
    return blob ?? file
  }
  catch {
    return file
  }
  finally {
    URL.revokeObjectURL(url)
  }
}
