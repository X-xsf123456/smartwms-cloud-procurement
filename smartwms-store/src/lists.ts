import type { Product } from './shop'

export type ListLine = Pick<Product, 'code' | 'name' | 'unit' | 'price'> & { product_id: number; qty: number }
export type SavedList = { id: number; name: string; revision: number; items: ListLine[] }

export function listLine(p: Product, qty: number): ListLine {
  return { product_id: p.id, code: p.code, name: p.name, price: p.price, unit: p.unit, qty }
}

// The input is exactly two columns, including when pasted from a spreadsheet.
export function parseLines(input: string, catalog: Product[], current: ListLine[]) {
  const byCode = new Map(catalog.map((p) => [p.code.toLowerCase(), p]))
  const merged = new Map(current.map((line) => [line.product_id, { ...line }]))
  const errors: string[] = []
  const found = new Set<number>()
  let units = 0
  input.split(/\r\n?|\n/).forEach((text, i) => {
    const value = text.trim()
    if (!value || (i === 0 && /^sku[\s,，]+(数量|qty)$/i.test(value))) return
    const m = value.match(/^(.{1,50}?)(?:\s*[,，]\s*|\s+)(\d+)$/)
    const qty = Number(m?.[2])
    const p = m && byCode.get(m[1].toLowerCase())
    const problem = (description: string) => errors.push('第 ' + (i + 1) + ' 行 · ' + description)
    if (!m || !Number.isSafeInteger(qty) || qty < 1 || qty > 9999)
      return problem('请填写 SKU 和 1–9999 的整数数量')
    if (!p) return problem('未找到商品 ' + m[1])
    const row = merged.get(p.id) || listLine(p, 0)
    if (row.qty + qty > 9999) return problem(p.code + ' 合并后超过 9999')
    row.qty += qty
    merged.set(p.id, row)
    found.add(p.id)
    units += qty
  })
  if (merged.size > 100) errors.push('合并后超过 100 款商品')
  return { lines: Array.from(merged.values()), errors, count: found.size, units }
}

export function exportList(name: string, items: ListLine[], products: Map<number, Product>) {
  function cell(value: string | number) {
    const s = String(value).replace(/[\r\n\t]/g, ' ')
    const escaped = /^\s*[=+\-@]/.test(s) ? "'" + s : s
    return '"' + escaped.replaceAll('"', '""') + '"'
  }
  const rows: (string | number)[][] = [
    ['SKU', '数量', '商品名称', '单位', '当前单价（元）', '小计（元）', '单仓可购', '状态'],
  ]
  for (const item of items) {
    const p = products.get(item.product_id)
    const info = p || item
    rows.push([
      info.code,
      item.qty,
      info.name,
      info.unit,
      p ? p.price.toFixed(2) : '',
      p ? ((Math.round(p.price * 100) * item.qty) / 100).toFixed(2) : '',
      p?.available ?? 0,
      !p ? '已下架' : p.available < item.qty ? '库存不足' : '有货',
    ])
  }
  const csv = rows.map((row) => row.map(cell).join(',')).join('\r\n')
  const link = document.createElement('a')
  link.href = URL.createObjectURL(new Blob(['\uFEFF', csv], { type: 'text/csv;charset=utf-8' }))
  link.download = (name || '采购清单').replace(/[\\/:*?"<>|]/g, '_') + '.csv'
  link.click()
  setTimeout(() => URL.revokeObjectURL(link.href), 1000)
}
