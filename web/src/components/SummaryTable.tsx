import { useState } from 'react'
import type { MonthSummary } from '../api'
import { formatCents, parseDollars } from '../money'

interface Props {
  summary: MonthSummary
  onSetBudget: (categoryId: number, limitCents: number) => Promise<void>
  onSelectCategory: (categoryId: number) => void
}

export function SummaryTable({ summary, onSetBudget, onSelectCategory }: Props) {
  const [editing, setEditing] = useState<number | null>(null)
  const [draft, setDraft] = useState('')
  const [error, setError] = useState<string | null>(null)

  const startEdit = (categoryId: number, limitCents: number | null) => {
    setEditing(categoryId)
    setDraft(limitCents == null ? '' : (limitCents / 100).toFixed(2))
    setError(null)
  }

  const save = async (categoryId: number) => {
    const cents = parseDollars(draft)
    if (cents == null) {
      setError('Enter an amount like 250 or 250.00')
      return
    }
    try {
      await onSetBudget(categoryId, cents)
      setEditing(null)
    } catch (e) {
      setError(`Could not save the budget: ${e instanceof Error ? e.message : String(e)}`)
    }
  }

  return (
    <section aria-label="Budget summary">
      <div className="totals">
        <div><span>Income</span><strong>{formatCents(summary.incomeCents)}</strong></div>
        <div><span>Spending</span><strong>{formatCents(summary.spendingCents)}</strong></div>
        <div><span>Uncategorized</span><strong>{formatCents(summary.uncategorizedCents)}</strong></div>
      </div>
      <table>
        <thead>
          <tr><th>Category</th><th>Spent</th><th>Budget</th><th>Left</th><th /></tr>
        </thead>
        <tbody>
          {summary.categories.map((c) => {
            const pct = c.limitCents ? Math.min(100, Math.round((c.spentCents / c.limitCents) * 100)) : 0
            return (
              <tr key={c.categoryId} className={c.overBudget ? 'over' : undefined}>
                <td>
                  <button className="link" onClick={() => onSelectCategory(c.categoryId)}>{c.name}</button>
                  {c.limitCents != null && (
                    <div className="bar" role="progressbar" aria-label={`${c.name} budget used`}
                      aria-valuenow={pct} aria-valuemin={0} aria-valuemax={100}>
                      <span style={{ width: `${pct}%` }} />
                    </div>
                  )}
                </td>
                <td>{formatCents(c.spentCents)}</td>
                <td>
                  {editing === c.categoryId ? (
                    <form onSubmit={(e) => { e.preventDefault(); void save(c.categoryId) }}>
                      <input aria-label={`${c.name} budget`} value={draft} autoFocus
                        onChange={(e) => setDraft(e.target.value)} />
                      <button type="submit">Save</button>
                    </form>
                  ) : c.limitCents == null ? '—' : formatCents(c.limitCents)}
                </td>
                <td>{c.remainingCents == null ? '' : c.overBudget
                  ? <span className="warn">{formatCents(-c.remainingCents)} over</span>
                  : formatCents(c.remainingCents)}</td>
                <td>
                  {editing !== c.categoryId && (
                    <button onClick={() => startEdit(c.categoryId, c.limitCents)}>
                      {c.limitCents == null ? 'Set budget' : 'Edit'}
                    </button>
                  )}
                </td>
              </tr>
            )
          })}
        </tbody>
      </table>
      {error && <p role="alert" className="warn">{error}</p>}
    </section>
  )
}
