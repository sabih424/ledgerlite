export interface Category { id: number; name: string }
export interface Txn { id: number; postedOn: string; description: string; amountCents: number; categoryId: number | null }
export interface Page<T> { items: T[]; total: number; page: number; size: number }
export interface RowError { line: number; reason: string }
export interface ImportResult {
  batchId: number; rowsTotal: number; inserted: number; duplicates: number
  rejected: number; categorized: number; errors: RowError[]
}
export interface CategoryLine {
  categoryId: number; name: string; spentCents: number; limitCents: number | null
  remainingCents: number | null; overBudget: boolean; txnCount: number
}
export interface MonthSummary {
  month: string; incomeCents: number; spendingCents: number; uncategorizedCents: number
  categories: CategoryLine[]
}

export class ApiError extends Error {
  readonly status: number
  constructor(status: number, message: string) {
    super(message)
    this.status = status
  }
}

async function call<T>(path: string, init?: RequestInit): Promise<T> {
  const res = await fetch(path, init)
  if (!res.ok) {
    let detail = res.statusText
    try {
      const body = await res.json()
      detail = body.detail ?? detail
    } catch {
      // not JSON; keep the status text
    }
    throw new ApiError(res.status, detail)
  }
  return res.status === 204 ? (undefined as T) : ((await res.json()) as T)
}

const json = (method: string, body: unknown): RequestInit => ({
  method,
  headers: { 'Content-Type': 'application/json' },
  body: JSON.stringify(body),
})

export const api = {
  categories: () => call<Category[]>('/api/categories'),
  summary: (month: string) => call<MonthSummary>(`/api/summary?month=${month}`),
  transactions: (month: string, opts: { categoryId?: number; uncategorized?: boolean; page?: number; size?: number } = {}) => {
    const q = new URLSearchParams({ month, page: String(opts.page ?? 0), size: String(opts.size ?? 25) })
    if (opts.uncategorized) q.set('uncategorized', 'true')
    else if (opts.categoryId != null) q.set('categoryId', String(opts.categoryId))
    return call<Page<Txn>>(`/api/transactions?${q}`)
  },
  importCsv: (file: File) => {
    const form = new FormData()
    form.append('file', file)
    return call<ImportResult>('/api/imports', { method: 'POST', body: form })
  },
  recategorize: (id: number, categoryId: number | null) =>
    call<Txn>(`/api/transactions/${id}`, json('PATCH', { categoryId })),
  setBudget: (month: string, categoryId: number, limitCents: number) =>
    call<void>(`/api/budgets/${month}/${categoryId}`, json('PUT', { limitCents })),
  clearBudget: (month: string, categoryId: number) =>
    call<void>(`/api/budgets/${month}/${categoryId}`, { method: 'DELETE' }),
  addRule: (pattern: string, categoryId: number, priority = 0) =>
    call<{ id: number }>('/api/rules', json('POST', { pattern, categoryId, priority })),
  applyRules: () => call<{ updated: number }>('/api/rules/apply', { method: 'POST' }),
}
