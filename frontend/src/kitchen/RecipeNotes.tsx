import type { RecipeDetail } from '../types'

export function ServingControl({ value, onChange }: { value: number; onChange: (value: number) => void }) {
  return (
    <label className="serving-control">
      Khẩu phần
      <select aria-label="Số khẩu phần" value={value} onChange={(e) => onChange(Number(e.target.value))}>
        {Array.from({ length: 12 }, (_, i) => i + 1).map((n) => <option key={n} value={n}>{n} người</option>)}
      </select>
    </label>
  )
}

export function RecipeNotes({ dish }: { dish: RecipeDetail }) {
  if (!dish.sources?.length) return null
  return (
    <section className="recipe-notes">
      <h2>Nguồn và lưu ý</h2>
      <p>{dish.sourceNote}</p>
      {dish.sources.map((s) => (
        <p key={s.url}><a href={s.url} target="_blank" rel="noreferrer">{s.title}</a> <small>Đọc ngày {s.accessedAt}</small></p>
      ))}
      <p>Định lượng gốc cho {dish.servings} người. Khi đổi khẩu phần, lượng trong danh sách được quy đổi; lượng ghi trong từng bước vẫn theo công thức gốc. Nước ngâm, dầu chiên và thời gian cần điều chỉnh theo nồi và số mẻ.</p>
      <p>Kiểm tra nhãn gia vị và thực phẩm đóng gói nếu có dị ứng. Chưa có số liệu dinh dưỡng cho công thức đã chuẩn hóa.</p>
      <details>
        <summary>Kiểm tra độ chín an toàn</summary>
        <p>Dùng nhiệt kế thực phẩm ở phần dày nhất: gia cầm 74°C; thịt xay và món trứng 71°C; món trộn hấp/nướng có thịt 74°C; cá 63°C; thịt heo hoặc bò nguyên miếng 63°C rồi nghỉ ít nhất 3 phút. Tôm, cua phải chín đục; nghêu phải mở vỏ khi nấu, bỏ con không mở. Hâm nóng đồ ăn đã nấu đến 74°C. Màu sắc và thời gian chỉ để tham khảo.</p>
        <a href="https://www.foodsafety.gov/food-safety-charts/safe-minimum-internal-temperatures" target="_blank" rel="noreferrer">Hướng dẫn nhiệt độ của FoodSafety.gov</a>
      </details>
    </section>
  )
}
