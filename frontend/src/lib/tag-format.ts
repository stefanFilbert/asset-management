/** A sample tag in a format, as the server makes it (see TagFormat on the server). */
export function sampleTag(format: string, prefix = 'AST-LPT', seq = 42, year = new Date().getFullYear()) {
  return format.replace(/\{(PREFIX|YYYY|YY|N+)\}/g, (_, token: string) => {
    if (token === 'PREFIX') return prefix
    if (token === 'YYYY') return String(year)
    if (token === 'YY') return String(year % 100).padStart(2, '0')
    return String(seq).padStart(token.length, '0')
  })
}
