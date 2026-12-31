import { useState } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router-dom'
import {
  ArrowsClockwise,
  ArrowRight,
  Users,
  SunHorizon,
  CaretDown,
  Leaf,
  CheckCircle,
  Minus,
  Plus,
  Basket,
  CookingPot,
  DotsThree,
  CalendarPlus,
  Trash,
} from '@phosphor-icons/react'
import { useKitchen, useSuggestions } from './store'
import {
  day,
  needs,
  group,
  groups,
  household,
  soon,
  expired,
  mergeList,
  names,
  stockKey,
} from './model'
import { Sheet, Photo, Meta, Notice, Back } from './ui'
import type { RecipeDetail } from '../types'
import './today.css'

export function Today() {
  const k = useKitchen()
  const [params] = useSearchParams()
  const date = day(params.has('mai') ? 1 : 0)
  if (k.preferences.loading || k.menu.loading || k.pantry.loading) return <Notice />
  if (k.preferences.error)
    return <Notice message="Không đọc được hồ sơ dị ứng" retry={k.preferences.reload} />
  if (k.menu.error) return <Notice message="Chưa tải được thực đơn" retry={k.menu.reload} />
  return <Suggestions key={date} date={date} />
}
function Suggestions({ date }: { date: string }) {
  const safe = useSuggestions()
  const { url } = useKitchen()
  if (safe.loading) return <Notice />
  if (safe.error)
    return (
      <Notice message="Chưa kiểm tra được hồ sơ ăn uống" retry={safe.reload}>
        <Link className="text-link" to={url('/tai-khoan/an-uong')}>
          Xem hồ sơ
        </Link>
      </Notice>
    )
  return <Plan date={date} candidates={safe.candidates} />
}
function Plan({ date, candidates }: { date: string; candidates: RecipeDetail[] }) {
  const { demo, book, patch, stock, menu, prefs, pantry, url } = useKitchen()
  const nav = useNavigate()
  const tomorrow = date !== day(),
    meal = book.meals[date]
  const [guests, setGuests] = useState(meal?.people ?? household(prefs))
  const [custom, choose] = useState<string[] | null>(null)
  const [sheet, setSheet] = useState<number | 'guests' | 'more' | 'cancel' | null>(null)
  const [editing, edit] = useState(false)
  const chosen = meal && !editing
  const lack = (r: RecipeDetail) => needs([r], stock, guests)
  const slots = guests === 1 ? [0, candidates.some((r) => group(r) === 1) ? 1 : 2] : [0, 1, 2]
  const suggested = slots
    .map(
      (g) =>
        candidates
          .filter((r) => group(r) === g)
          .sort((a, b) => {
            const score = (r: RecipeDetail) =>
              names(lack(r), 'must').length -
              r.ingredients.filter((i) => {
                const f = stock[stockKey(i.name)]
                return f && soon(f) && f.level !== 'out' && !expired(f)
              }).length *
                2
            return (
              (tomorrow
                ? Number(book.meals[day()]?.ids.includes(a.id)) -
                  Number(book.meals[day()]?.ids.includes(b.id))
                : 0) || (!demo && Object.keys(stock).length ? score(a) - score(b) : 0)
            )
          })[0]?.id,
    )
    .filter(Boolean)
  const ids = custom ?? (chosen ? meal.ids : suggested)
  const dishes = ids
    .map((id) => menu.value.find((r) => r.id === id))
    .filter((r): r is RecipeDetail => !!r)
  const invalid = dishes.some((r) => !candidates.includes(r)) || ids.length !== dishes.length
  const lines = chosen
    ? book.list.filter((l) => l.days.includes(date) && !l.checked)
    : needs(dishes, stock, guests)
  const must = names(lines, 'must'),
    extra = names(lines, 'extra'),
    low = names(lines, 'low'),
    count = must.length
  const available = Object.values(stock).filter((f) => f.level !== 'out' && !expired(f))
  const urgent = available
    .filter(soon)
    .sort((a, b) => a.expiry.localeCompare(b.expiry))
    .slice(0, 3)
  function commit() {
    patch({
      meals: { ...book.meals, [date]: { people: guests, ids } },
      list: mergeList(book.list, lines, date),
    })
    edit(false)
    choose(null)
    if (tomorrow) nav(url())
  }
  function cancel() {
    const meals = { ...book.meals }
    delete meals[date]
    patch({ meals, list: mergeList(book.list, [], date) })
    setSheet(null)
    choose(null)
    if (tomorrow) nav(url())
  }
  function start() {
    nav(url('/nau/' + date))
  }
  if (chosen && meal.cooked) {
    const next = book.meals[day(1)]
    return (
      <section className="paper finished">
        <img alt="" src="/assets/kitchen/supper.webp" />
        <h1>Bữa tối đã xong!</h1>
        <p>Chúc cả nhà ngon miệng.</p>
        {next && (
          <p>
            Ngày mai · {next.ids.map((id) => menu.value.find((r) => r.id === id)?.name).join(', ')}
          </p>
        )}
        <Link className="primary" to={url() + '?mai'}>
          {next ? 'Xem bữa ngày mai' : 'Lên bữa ngày mai'}
          <ArrowRight />
        </Link>
      </section>
    )
  }
  const current = typeof sheet === 'number' ? dishes[sheet] : undefined
  function change() {
    setSheet(null)
    edit(true)
    choose(invalid ? null : ids)
  }
  function swap(next: string[]) {
    choose(next)
    setSheet(null)
  }
  const alternatives = candidates.filter(
    (r) => !ids.includes(r.id) && current && group(r) === group(current),
  )
  const single = candidates.find((r) => group(r) === 3)
  return (
    <>
      {tomorrow && <Back to="/" label="Hôm nay" />}
      <div className="today">
        <header className="paper dinner-window">
          <img alt="" src="/assets/kitchen/dusk.webp" fetchPriority="high" />
          <time dateTime={date}>
            <SunHorizon weight="duotone" />
            {new Date(date + 'T12:00:00').toLocaleDateString('vi-VN', {
              weekday: 'long',
              day: 'numeric',
              month: 'long',
            })}
          </time>
          <h1>
            {tomorrow ? (
              'Bữa ngày mai'
            ) : chosen ? (
              'Bữa tối nay'
            ) : (
              <>
                Tối nay <em>ăn gì?</em>
              </>
            )}
          </h1>
          <div className="title-actions">
            <button
              className="outline guests"
              disabled={!!chosen}
              onClick={() => setSheet('guests')}
            >
              <Users />
              {guests} người{!chosen && <CaretDown />}
            </button>
            {dishes.length > 0 && <span className="dish-count">{dishes.length} món</span>}
            {chosen && (
              <button
                className="icon"
                aria-label="Tùy chọn bữa ăn"
                onClick={() => setSheet('more')}
              >
                <DotsThree weight="bold" />
              </button>
            )}
          </div>
        </header>
        <section>
          {chosen ? (
            <p className="hint chosen">
              <CheckCircle weight="fill" />
              Đã chốt bữa · {count ? 'Còn ' + count + ' thứ phải mua' : 'Nấu được rồi'}
            </p>
          ) : pantry.error ? (
            <div className="warning">
              Không đọc được tủ lạnh. <button onClick={pantry.reload}>Thử lại</button>
            </div>
          ) : !available.length ? (
            <p className="hint">
              Tủ lạnh trống. <Link to={url('/tu-lanh')}>Thêm nguyên liệu</Link>
            </p>
          ) : (
            <p className="hint">
              <Leaf weight="duotone" />
              {urgent.length
                ? 'Nên dùng sớm: ' + urgent.map((f) => f.name).join(', ')
                : 'Gợi ý từ nguyên liệu trong tủ lạnh'}
            </p>
          )}
          {invalid && <p className="warning">Bữa này không còn phù hợp với hồ sơ. Hãy đổi món.</p>}
          <div className="dish-list">
            {dishes.map((r, i) => (
              <article className="dish" key={r.id}>
                <Link to={url('/cong-thuc/' + r.id)}>
                  <Photo dish={r} />
                  <div>
                    <span className="kind">{groups[group(r)]}</span>
                    <h2>{r.name}</h2>
                    <Meta dish={r} lines={pantry.error ? undefined : lack(r)} />
                  </div>
                </Link>
                {!chosen && (
                  <button className="swap" aria-label={'Đổi ' + r.name} onClick={() => setSheet(i)}>
                    <ArrowsClockwise />
                    Đổi
                  </button>
                )}
              </article>
            ))}
            {chosen && !tomorrow && (
              <Link className="text-link" to={url('/tim-kiem')}>
                <Plus />
                Thêm món
              </Link>
            )}
          </div>
          {!chosen &&
            !custom &&
            slots
              .filter((g) => !dishes.some((d) => group(d) === g))
              .map((g) => (
                <p key={g} className="warning">
                  Không còn {groups[g].toLowerCase()} nào hợp{' '}
                  {prefs.some((p) => p.type === 'DIET') ? 'chế độ chay' : 'hồ sơ ăn uống'}.
                </p>
              ))}
          {!dishes.length && (
            <Link className="text-link" to={url('/tai-khoan/an-uong')}>
              Xem hồ sơ ăn uống <ArrowRight />
            </Link>
          )}
          {chosen && invalid && (
            <button className="outline" onClick={change}>
              Đổi món
            </button>
          )}
        </section>
        <aside className="paper summary">
          <div className="shopping-preview">
            <h2>
              {count || pantry.error || !dishes.length ? (
                <Basket weight="duotone" />
              ) : (
                <CheckCircle weight="duotone" />
              )}
              {pantry.error
                ? 'Chưa rõ nguyên liệu'
                : !dishes.length
                  ? 'Chưa có bữa phù hợp'
                  : count
                    ? 'Cần mua thêm'
                    : 'Đã đủ đồ chính'}
            </h2>
            {!pantry.error && (
              <>
                {lines
                  .filter((l) => !l.review)
                  .slice(0, 5)
                  .map((l) => (
                    <div className="mini-line" key={l.name}>
                      <span>{l.name}</span>
                      <small>{l.sources[0].split(' · ')[0]}</small>
                    </div>
                  ))}
                {count > 5 && <small>Và {count - 5} thứ khác</small>}
                {!!dishes.length && (
                  <p>
                    {[
                      extra.length && 'Thiếu ' + extra.length + ' thứ phụ, vẫn nấu được.',
                      low.length && low.length + ' thứ sắp hết, nên kiểm tra lại.',
                    ]
                      .filter(Boolean)
                      .join(' ') || (count ? '' : 'Bạn có thể bắt đầu nấu.')}
                  </p>
                )}
              </>
            )}
          </div>
          {!pantry.error && count + extra.length > 0 && (
            <p className="to-buy mobile-only">
              <strong>{count ? 'Phải mua: ' : 'Thiếu đồ phụ: '}</strong>
              {(count ? must : extra).join(', ')}
              {!count && '. Vẫn nấu được.'}
            </p>
          )}
          <div className="actions">
            {!chosen ? (
              <button
                className="primary"
                disabled={!ids.length || pantry.error || invalid}
                onClick={commit}
              >
                Chốt bữa này <ArrowRight />
              </button>
            ) : count ? (
              <>
                <button className="primary" disabled={invalid} onClick={() => nav(url('/di-cho'))}>
                  <Basket /> Đi chợ
                </button>
                <button className="text-link" disabled={invalid} onClick={start}>
                  Nấu luôn
                </button>
              </>
            ) : (
              <button className="primary" disabled={invalid} onClick={start}>
                <CookingPot /> Bắt đầu nấu
              </button>
            )}
            {editing && (
              <button
                className="text-link"
                onClick={() => {
                  edit(false)
                  choose(null)
                  setGuests(meal.people)
                }}
              >
                Giữ bữa cũ
              </button>
            )}
          </div>
        </aside>
      </div>
      {sheet === 'guests' && (
        <Sheet title="Số người ăn" close={() => setSheet(null)}>
          <div className="counter">
            <button
              className="icon"
              disabled={guests <= 1}
              aria-label="Giảm"
              onClick={() => setGuests(guests - 1)}
            >
              <Minus />
            </button>
            {guests} người
            <button className="icon" aria-label="Tăng" onClick={() => setGuests(guests + 1)}>
              <Plus />
            </button>
          </div>
          <button className="primary" onClick={() => setSheet(null)}>
            Xong
          </button>
        </Sheet>
      )}
      {sheet === 'more' && (
        <Sheet title={tomorrow ? 'Bữa ngày mai' : 'Bữa tối nay'} close={() => setSheet(null)}>
          <button className="choice" onClick={change}>
            <ArrowsClockwise />
            Đổi món
          </button>
          {!tomorrow && (
            <Link className="choice" to={url() + '?mai'}>
              <CalendarPlus />
              {book.meals[day(1)] ? 'Xem bữa ngày mai' : 'Lên bữa ngày mai'}
            </Link>
          )}
          <button className="choice danger" onClick={() => setSheet('cancel')}>
            <Trash />
            Hủy bữa
          </button>
        </Sheet>
      )}
      {sheet === 'cancel' && (
        <Sheet title="Hủy bữa này?" close={() => setSheet(null)}>
          <p>Những thứ chưa mua cho bữa này sẽ rời khỏi Đi chợ.</p>
          <div className="actions">
            <button className="primary" onClick={() => setSheet(null)}>
              Giữ bữa
            </button>
            <button className="text-link danger" onClick={cancel}>
              Hủy bữa
            </button>
          </div>
        </Sheet>
      )}
      {current && (
        <Sheet title="Đổi món" close={() => setSheet(null)}>
          {alternatives.map((r) => (
            <button
              key={r.id}
              className="choice"
              onClick={() => swap(ids.map((id) => (id === current.id ? r.id : id)))}
            >
              <Photo dish={r} />
              <div>
                {r.name}
                <Meta dish={r} lines={lack(r)} />
              </div>
            </button>
          ))}
          {!alternatives.length && (
            <p>Không còn {groups[group(current)].toLowerCase()} khác phù hợp.</p>
          )}
          {ids.length > 1 && (
            <button className="choice" onClick={() => swap(ids.filter((id) => id !== current.id))}>
              <Minus />
              Bỏ món này
            </button>
          )}
          {single && current !== single && (
            <button className="choice" onClick={() => swap([single.id])}>
              <CookingPot />
              Ăn một món thôi · {single.name}
            </button>
          )}
          {custom && (
            <button
              className="choice"
              onClick={() => {
                choose(null)
                setSheet(null)
              }}
            >
              Trở về bữa gợi ý
            </button>
          )}
        </Sheet>
      )}
    </>
  )
}
