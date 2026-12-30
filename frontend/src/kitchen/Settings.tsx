import { useState, type FormEvent } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { ArrowUpRight, Check, Minus, Plus } from '@phosphor-icons/react'
import { DIET_NOTE } from '../lib/labels'
import { allergies, household, keyOf } from './model'
import { useKitchen } from './store'
import { Back, Notice } from './ui'
import type { DietaryPreference } from '../types'
import './settings.css'

const options = [
  ['an-uong', 'Ăn uống', 'Dị ứng, chế độ ăn và mục tiêu calo'],
  ['gia-dinh', 'Gia đình', 'Số người ăn mỗi bữa'],
  ['ca-nhan', 'Cá nhân', 'Tên và ảnh đại diện'],
] as const
function Initials({ name, src }: { name: string; src: string | null }) {
  const [broken, setBroken] = useState('')
  const letters = name
    .trim()
    .split(/\s+/)
    .slice(-2)
    .map((part) => part[0])
    .join('')
    .toUpperCase()
  return (
    <span className="portrait">
      {src && broken !== src ? <img src={src} alt="" onError={() => setBroken(src)} /> : letters}
    </span>
  )
}
function Illustration({ slug }: { slug: string }) {
  return <img className="profile-art" alt="" src={'/assets/kitchen/' + slug + '.webp'} />
}
export function Settings() {
  const { user, url, prefs, preferences, goal } = useKitchen()
  const { page } = useParams()
  const section = options.find(([slug]) => slug === page)
  if (section && page !== 'ca-nhan') {
    if (preferences.loading || (page === 'an-uong' && goal.loading)) return <Notice />
    if (preferences.error)
      return <Notice message="Không đọc được hồ sơ" retry={preferences.reload} />
    if (page === 'an-uong' && goal.error)
      return <Notice message="Không đọc được mục tiêu calo" retry={goal.reload} />
  }
  return (
    <div className={section ? 'settings preferences' : 'account-home'}>
      {section ? (
        <>
          <Back label="Tài khoản" to="/tai-khoan" />
          <div className="preferences-heading">
            <Illustration slug={section[0]} />
            <h1>{section[1]}</h1>
          </div>
          <Form key={page} page={section[0]} />
        </>
      ) : (
        <>
          <h1>Tài khoản</h1>
          <section className="paper profile-cover">
            <img className="home-scene" src="/assets/kitchen/table.webp" alt="" />
            <div className="home-owner">
              <Initials src={user.avatarUrl} name={user.fullName || user.email} />
              <div>
                <h2>{user.fullName || 'Tài khoản'}</h2>
                <p>{user.email}</p>
              </div>
            </div>
          </section>
          <nav aria-label="Cài đặt tài khoản" className="profile-links">
            {options.map(([slug, label, description]) => (
              <Link key={slug} className="paper" to={url('/tai-khoan/' + slug)}>
                <Illustration slug={slug} />
                <span>
                  <strong>{label}</strong>
                  <small>
                    {slug === 'gia-dinh' && !preferences.loading && !preferences.error
                      ? household(prefs) + ' người mỗi bữa'
                      : description}
                  </small>
                </span>
                <ArrowUpRight />
              </Link>
            ))}
          </nav>
        </>
      )}
    </div>
  )
}
function Form({ page }: { page: string }) {
  const { user, saveUser, url, goal, book, prefs, savePrefs, saveGoal } = useKitchen()
  const nav = useNavigate()
  const [name, rename] = useState(user.fullName || '')
  const [avatar, photo] = useState(user.avatarUrl || '')
  const [people, size] = useState(household(prefs))
  const [avoid, set] = useState(
    prefs
      .filter((p) => p.type === 'ALLERGY')
      .map((p) => allergies.find((a) => keyOf(a) === keyOf(p.value)) || p.value),
  )
  const [diet, select] = useState(
    prefs
      .filter((p) => p.type === 'DIET')
      .map((p) => (keyOf(p.value) === 'thuan chay' ? 'Thuần chay' : 'Chay'))[0] || '',
  )
  const [exception, accept] = useState(prefs.some((p) => p.type === 'ALLERGY_EXCEPTION'))
  const [calories, target] = useState(String(book.calories ?? goal.value?.calorieTarget ?? ''))
  const [error, fail] = useState('')
  const [busy, saving] = useState(false)
  const fish = avoid.includes('Cá') || avoid.includes('Hải sản')
  function toggle(a: string) {
    const next = avoid.includes(a) ? avoid.filter((x) => x !== a) : [...avoid, a]
    set(next)
    if (!next.includes('Cá') && !next.includes('Hải sản')) accept(false)
  }
  async function submit(e: FormEvent) {
    e.preventDefault()
    saving(true)
    fail('')
    try {
      if (page === 'ca-nhan') await saveUser(name.trim(), avatar.trim())
      else if (page === 'gia-dinh')
        await savePrefs([
          ...prefs.filter((p) => p.type !== 'HOUSEHOLD_SIZE'),
          { id: 0, type: 'HOUSEHOLD_SIZE', value: people + ' người' },
        ])
      else {
        const next: DietaryPreference[] = prefs.filter(
          (p) => !['ALLERGY', 'DIET', 'ALLERGY_EXCEPTION'].includes(p.type),
        )
        for (const value of avoid) next.push({ id: 0, type: 'ALLERGY', value })
        if (diet) next.push({ id: 0, type: 'DIET', value: diet })
        if (fish && exception)
          next.push({ id: 0, type: 'ALLERGY_EXCEPTION', value: 'nước mắm, dầu hào' })
        if (calories && Number(calories) !== goal.value?.calorieTarget)
          await saveGoal(Number(calories))
        await savePrefs(next)
      }
      nav(url('/tai-khoan'), { replace: true })
    } catch (e) {
      fail(e instanceof Error ? e.message : 'Chưa lưu được thay đổi. Hãy thử lại.')
      saving(false)
    }
  }
  return (
    <form className="paper stack" onSubmit={submit}>
      {page === 'ca-nhan' ? (
        <>
          <div className="portrait-preview">
            <Initials
              name={name || user.email}
              src={/^https?:\/\//i.test(avatar) ? avatar : null}
            />
          </div>
          <label>
            Họ tên
            <input required maxLength={100} value={name} onChange={(e) => rename(e.target.value)} />
          </label>
          <label>
            Đường dẫn ảnh đại diện
            <input
              type="url"
              placeholder="https://"
              value={avatar}
              onChange={(e) => photo(e.target.value)}
            />
          </label>
        </>
      ) : page === 'gia-dinh' ? (
        <fieldset className="household-count">
          <legend>Nhà mình thường nấu cho mấy người?</legend>
          <div className="counter">
            <button
              className="icon"
              type="button"
              aria-label="Giảm số người"
              disabled={people <= 1}
              onClick={() => size(people - 1)}
            >
              <Minus />
            </button>
            <output>{people} người</output>
            <button
              className="icon"
              type="button"
              aria-label="Tăng số người"
              disabled={people >= 12}
              onClick={() => size(people + 1)}
            >
              <Plus />
            </button>
          </div>
        </fieldset>
      ) : (
        <>
          <fieldset>
            <legend>Dị ứng</legend>
            <div className="picks">
              {[...new Set([...allergies, ...avoid])].map((a) => (
                <button
                  className="outline"
                  type="button"
                  key={a}
                  aria-pressed={avoid.includes(a)}
                  onClick={() => toggle(a)}
                >
                  {avoid.includes(a) && <Check />}
                  {a}
                </button>
              ))}
            </div>
          </fieldset>
          {fish && (
            <label className="exception">
              <input
                type="checkbox"
                checked={exception}
                onChange={(e) => accept(e.target.checked)}
              />
              Tôi dùng được nước mắm, dầu hào
            </label>
          )}
          <fieldset>
            <legend>Chế độ ăn</legend>
            <div className="picks">
              {['Chay', 'Thuần chay'].map((a) => (
                <button
                  type="button"
                  className="outline"
                  key={a}
                  aria-pressed={diet === a}
                  onClick={() => select(diet === a ? '' : a)}
                >
                  {a}
                </button>
              ))}
            </div>
          </fieldset>
          <label>
            Mục tiêu calo mỗi ngày
            <input
              type="number"
              min="1"
              required={!!goal.value}
              inputMode="numeric"
              placeholder="Chưa đặt"
              value={calories}
              onChange={(e) => target(e.target.value)}
            />
          </label>
          <p>{DIET_NOTE}</p>
        </>
      )}
      {error && (
        <p className="danger" role="alert">
          {error}
        </p>
      )}
      <button className="primary" disabled={busy || (page === 'ca-nhan' && !name.trim())}>
        {busy ? 'Đang lưu…' : 'Lưu thay đổi'}
      </button>
    </form>
  )
}
