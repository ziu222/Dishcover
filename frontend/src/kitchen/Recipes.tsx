import { useState } from 'react'
import { Link, useNavigate, useParams, useSearchParams } from 'react-router-dom'
import {
  MagnifyingGlass,
  Clock,
  CookingPot,
  CheckCircle,
  Basket,
  WarningCircle,
} from '@phosphor-icons/react'
import { useKitchen, useDish, useCatalog, useSuggestions } from './store'
import { addToMeal, conflicts, day, household, keyOf, needs, slugs, status } from './model'
import { DIET_NOTE, DIFFICULTY_VI } from '../lib/labels'
import { Photo, Meta, Back, Notice } from './ui'
import { RecipeNotes, ServingControl } from './RecipeNotes'

export function Find() {
  const { url } = useKitchen()
  const catalog = useCatalog()
  const [params, set] = useSearchParams()
  const query = params.get('q') || '',
    level = params.get('do-kho') || '',
    tag = params.get('nhom') || ''
  const tags = [...new Set(catalog.value.flatMap((r) => r.tags))].sort((a, b) =>
    a.localeCompare(b, 'vi'),
  )
  const rows = catalog.value
    .filter(
      (r) =>
        (!level || level === r.difficulty) &&
        (!tag || r.tags.includes(tag)) &&
        keyOf([r.name, ...r.tags].join(' ')).includes(keyOf(query)),
    )
    .sort((a, b) => Number(slugs.includes(b.slug)) - Number(slugs.includes(a.slug)))
  function change(k: string, v: string) {
    const next = new URLSearchParams(params)
    if (v) next.set(k, v)
    else next.delete(k)
    set(next, { replace: true })
  }
  return (
    <>
      <h1>Tìm món</h1>
      {!catalog.loading && !catalog.error && <p className="catalog-count">{rows.length} món{query || level || tag ? ' phù hợp' : ' trong kho công thức'}</p>}
      <a className="text-link" href="/downloads/100-mon-viet.xlsx" download>Tải Excel món Việt</a>
      <div className="filters">
        <label>
          <MagnifyingGlass />
          <input
            aria-label="Tên món"
            type="search"
            placeholder="Bạn muốn nấu món gì?"
            value={query}
            onChange={(e) => change('q', e.target.value)}
          />
        </label>
        <select
          aria-label="Độ khó"
          value={level}
          onChange={(e) => change('do-kho', e.target.value)}
        >
          <option value="">Mọi độ khó</option>
          {Object.entries(DIFFICULTY_VI).map(([v, label]) => (
            <option value={v} key={v}>
              {label}
            </option>
          ))}
        </select>
        <select aria-label="Nhóm món" value={tag} onChange={(e) => change('nhom', e.target.value)}>
          <option value="">Tất cả nhóm</option>
          {tags.map((t) => (
            <option key={t} value={t}>
              {t}
            </option>
          ))}
        </select>
      </div>
      {catalog.loading ? (
        <Notice />
      ) : catalog.error ? (
        <Notice message="Không tải được danh sách món" retry={catalog.reload} />
      ) : !rows.length ? (
        <Notice message="Không tìm thấy món">
          <button className="outline" onClick={() => set({})}>
            Xóa bộ lọc
          </button>
        </Notice>
      ) : (
        <div className="results">
          {rows.map((r) => (
            <Link key={r.id} to={url('/cong-thuc/' + r.id)}>
              <Photo dish={r} />
              <h2>{r.name}</h2>
              <div className="meta">
                <span>
                  <Clock />
                  {r.cookTimeMinutes} phút
                </span>
                {DIFFICULTY_VI[r.difficulty]}
              </div>
            </Link>
          ))}
        </div>
      )}
    </>
  )
}

export function Detail() {
  const { id = '' } = useParams()
  return <Recipe key={id} id={id} />
}
function Recipe({ id }: { id: string }) {
  const [selectedServings, setSelectedServings] = useState<number | null>(null)
  const { book, patch, stock, pantry, url, prefs, preferences } = useKitchen()
  const safe = useSuggestions()
  const nav = useNavigate()
  const { value: r, loading, error, reload } = useDish(id)
  if (loading) return <Notice />
  if (error || !r)
    return (
      <Notice message="Không tìm thấy công thức" retry={reload}>
        <Back />
      </Notice>
    )
  const risks = conflicts(r, prefs)
  // Bữa tối nay đã nấu xong thì thêm vào bữa ngày mai.
  const later = !!book.meals[day()]?.cooked
  const date = day(later ? 1 : 0),
    dinner = later ? 'bữa ngày mai' : 'bữa tối'
  const toMeal = url() + (later ? '?mai' : '')
  const added = !!book.meals[date]?.ids.includes(id)
  const waiting = preferences.loading || pantry.loading || safe.loading
  const blocked = !waiting && (safe.error || !safe.cleared(r))
  function add() {
    patch(addToMeal(book, r!, date, stock, household(prefs)))
    nav(toMeal)
  }
  const picky = prefs.some((p) => p.type === 'ALLERGY' || p.type === 'DIET')
  const people = selectedServings ?? r.servings ?? 4
  const ratio = r.servings ? people / r.servings : 1
  const ingredients = (
    <section className="ingredients">
      <h2>Nguyên liệu</h2>
      {!!r.servings && <ServingControl value={people} onChange={setSelectedServings} />}
      {pantry.error && (
        <button className="text-link" onClick={pantry.reload}>
          Tải lại tủ lạnh
        </button>
      )}
      {r.ingredients.map((i, j) => {
        const level = status(i, stock)
        return (
          <div className="mini-line" key={j}>
            <span>{i.name}{i.amount != null && <small className="ingredient-amount">{+(i.amount * ratio).toFixed(1)} {i.unit}</small>}</span>
            <small className={level === 'plenty' ? 'good' : 'need'}>
              {pantry.error || pantry.loading ? (
                'Chưa rõ'
              ) : level === 'out' ? (
                <>
                  <Basket />
                  {i.essential ? 'Thiếu' : 'Thiếu, đồ phụ'}
                </>
              ) : level === 'low' ? (
                'Sắp hết'
              ) : (
                <>
                  <CheckCircle />
                  Có sẵn
                </>
              )}
            </small>
          </div>
        )
      })}
    </section>
  )
  return (
    <>
      <Back />
      <div className="split detail">
        <section>
          <Photo dish={r} />
          <h1>{r.name}</h1>
          <Meta
            dish={r}
            lines={pantry.error || pantry.loading ? undefined : needs([r], stock, 1)}
          />
          {r.prepTimeMinutes != null && r.cookingTimeMinutes != null && (
            <p className="recipe-timing">Chuẩn bị và chờ {r.prepTimeMinutes} phút, chế biến {r.cookingTimeMinutes} phút. Tổng thời gian dự kiến {r.cookTimeMinutes} phút.</p>
          )}
          {!r.steps.length && <p className="warning">Công thức chưa có hướng dẫn nấu.</p>}
          <div className="mobile-only">{ingredients}</div>
          <h2>Cách nấu</h2>
          {r.steps.map((s, i) => (
            <details className="step" key={i}>
              <summary>
                {i + 1}. {s.title}
              </summary>
              <p>{s.content}</p>
              <small>{s.durationMinutes} phút dự kiến</small>
            </details>
          ))}
          <RecipeNotes dish={r} />
        </section>
        <aside className="paper recipe-info">
          <div className="desktop-only">{ingredients}</div>
          {preferences.error ? (
            <div className="risk">
              <WarningCircle weight="fill" />
              <p>
                Chưa đọc được hồ sơ dị ứng. <button onClick={preferences.reload}>Thử lại</button>
              </p>
            </div>
          ) : risks.length ? (
            <div className="risk" role="alert">
              <WarningCircle weight="fill" />
              <p>
                <strong>Không hợp hồ sơ của bạn:</strong> {risks.join(', ')}.
              </p>
            </div>
          ) : (
            picky && <p className="diet-note">{DIET_NOTE}</p>
          )}
          {!risks.length && !preferences.error && blocked && !added && (
            <p className="diet-note">
              Chưa xác nhận được món này hợp hồ sơ ăn uống, nên chưa thêm vào {dinner} được.
            </p>
          )}
          {pantry.error && !added && (
            <p className="diet-note">Tải lại tủ lạnh để thêm món vào {dinner}.</p>
          )}
          <div className="recipe-actions">
            {added ? (
              <button className="outline" onClick={() => nav(toMeal)}>
                Xem {dinner}
              </button>
            ) : (
              !risks.length &&
              !preferences.error && (
                <button
                  className="outline"
                  disabled={!r.steps.length || waiting || blocked || pantry.error}
                  onClick={add}
                >
                  Thêm vào {dinner}
                </button>
              )
            )}
            <button
              className={risks.length || preferences.error ? 'outline wide' : 'primary'}
              disabled={!r.steps.length || preferences.loading}
              onClick={() => nav(url('/cong-thuc/' + id + '/nau'), { state: { servings: people } })}
            >
              <CookingPot />
              {risks.length ? 'Vẫn nấu món này' : 'Bắt đầu nấu'}
            </button>
          </div>
        </aside>
      </div>
    </>
  )
}
