/** Suggests a custom-field key from its label: lowercase ASCII, underscores, starts with a letter, ≤ 40 chars. */
export const fieldKeyFromLabel = (label: string) =>
  label
    .normalize('NFKD')
    .replace(/[̀-ͯ]/g, '')
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, '_')
    .replace(/^_+|_+$/g, '')
    .replace(/^(\d)/, 'f_$1')
    .slice(0, 40)
