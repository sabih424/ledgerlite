import type { Category, Page, Txn } from '../api'
import { formatCents } from '../money'

interface Props {
  page: Page<Txn>
  categories: Category[]
  onRecategorize: (txnId: number, categoryId: number | null) => void
  onPage: (page: number) => void
}

export function TransactionTable({ page, categories, onRecategorize, onPage }: Props) {
  const lastPage = Math.max(0, Math.ceil(page.total / page.size) - 1)
  if (page.total === 0) return <p>No transactions for this view.</p>
  return (
    <section aria-label="Transactions">
      <table>
        <thead>
          <tr><th>Date</th><th>Description</th><th>Amount</th><th>Category</th></tr>
        </thead>
        <tbody>
          {page.items.map((t) => (
            <tr key={t.id}>
              <td>{t.postedOn}</td>
              <td>{t.description}</td>
              <td className={t.amountCents < 0 ? undefined : 'in'}>{formatCents(t.amountCents)}</td>
              <td>
                <select aria-label={`Category for ${t.description}`} value={t.categoryId ?? ''}
                  onChange={(e) => onRecategorize(t.id, e.target.value === '' ? null : Number(e.target.value))}>
                  <option value="">Uncategorized</option>
                  {categories.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
                </select>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      <nav className="pager">
        <button disabled={page.page === 0} onClick={() => onPage(page.page - 1)}>Previous</button>
        <span>Page {page.page + 1} of {lastPage + 1} ({page.total} transactions)</span>
        <button disabled={page.page >= lastPage} onClick={() => onPage(page.page + 1)}>Next</button>
      </nav>
    </section>
  )
}
