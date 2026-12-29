# Hướng dẫn thiết kế hệ thống server SMP

Tài liệu ghi nhớ toàn bộ định hướng, cơ chế giữ lại / thay đổi / loại bỏ và đề xuất lịch sự kiện cho server SMP.

> [!NOTE]
> Các mục có nhãn **[Đề xuất]** là phương án sắp xếp gợi ý dựa trên yêu cầu gốc để dễ triển khai; các thông số chi tiết chưa chốt được tổng hợp ở mục cuối.

---

## 1. Hệ thống 4 mùa & biome

- **Buff / Debuff cơ bản theo 4 mùa** (giữ nguyên):
  - **Xuân:** Tăng tốc sinh trưởng (cây trồng).
  - **Hạ:** Nhanh đói hơn.
  - **Thu:** Tăng tỷ lệ rơi quặng.
  - **Đông:** Bị lạnh.
- **Tương tác theo biome:** Hiệu ứng mùa thay đổi tùy biome.
  - Ví dụ: Sa mạc luôn dễ đói bất kể đang ở mùa nào; đảo băng luôn bị lạnh; ...
- **Tỷ lệ xuất hiện sự kiện thay đổi theo mùa:**
  - **Xuân:** Ưu tiên sự kiện **trồng trọt / thu hoạch (bội thu)**.
  - **Hạ:** Ưu tiên sự kiện **câu cá**.
  - **Thu:** Ưu tiên sự kiện **khai thác / khai khoáng**.
  - **Đông:** Ưu tiên sự kiện **đánh quái**.
- **Thông báo chuyển mùa:** Không còn thưởng tuần nên broadcast sang mùa mới **chỉ hiện đúng 1 lần**.

---

## 2. Chu kỳ & tổ chức lại sự kiện

### Nguyên tắc chung
- Giữ cơ chế tổ chức sự kiện theo **chu kỳ 8 ngày**.
- Giữ cơ chế **sự kiện mùa** và **buff mùa**.
- **Tách riêng** các sự kiện:
  - **Bội thu (thu hoạch / trồng trọt)**
  - **Khai khoáng (đào quặng)**
  - **Câu cá**
- **Có thể mở rộng thêm:** Trading (giao dịch), Alchemy (giả kim / pha chế), ...
- **Thời lượng mới:** Các sự kiện **Câu cá**, **Đào quặng (Khai khoáng)**, **Thu hoạch (Bội thu)** tăng lên **2 ngày chơi** (thay vì 1 ngày như trước).
- **Nhịp độ hợp lý:** Xen kẽ **ngày chơi** và **ngày nghỉ**.

### [Đề xuất] Lịch sự kiện theo chu kỳ 8 ngày

#### Phương án khuyến nghị (2 sự kiện chính + ngày nghỉ + sự kiện phụ/cuối mùa)

| Ngày | Loại | Nội dung |
| :--- | :--- | :--- |
| **Ngày 1** | Nghỉ / Khởi động | Chỉ áp dụng buff/debuff mùa (broadcast mùa mới **1 lần** nếu trùng đầu mùa). |
| **Ngày 2 – 3** | Sự kiện chính A (**2 ngày**) | Chọn theo trọng số mùa (Xuân: Bội thu, Hạ: Câu cá, Thu: Khai khoáng, Đông: Đánh quái). |
| **Ngày 4** | **Ngày nghỉ** | Chế tạo, nâng cấp trang bị, sắp xếp kho, giao dịch tự do. |
| **Ngày 5 – 6** | Sự kiện chính B (**2 ngày**) | Khác sự kiện A (luân phiên trong nhóm Bội thu / Khai khoáng / Câu cá / Đánh quái; sau này có thể thêm Trading, Alchemy). |
| **Ngày 7** | Sự kiện phụ (**1 ngày**) | Xoay vòng **Kiến thiết** hoặc **Truy nã** giữa các chu kỳ. |
| **Ngày 8** | **Ngày nghỉ cuối chu kỳ** | Nghỉ ngơi chuẩn bị chu kỳ mới. **Riêng chu kỳ cuối mùa:** mở **Sàn đầu tư** (3 mã, giao dịch đúng 1 ngày). |

#### Phương án thay thế (đủ cả 3 sự kiện 2 ngày trong 1 chu kỳ 8 ngày)

| Ngày | Nội dung |
| :--- | :--- |
| **Ngày 1 – 2** | **Bội thu** (2 ngày) |
| **Ngày 3** | **Ngày nghỉ** |
| **Ngày 4 – 5** | **Khai khoáng** (2 ngày) |
| **Ngày 6** | **Ngày nghỉ** |
| **Ngày 7 – 8** | **Câu cá** (2 ngày) |

*(Ở phương án thay thế: các sự kiện Kiến thiết, Truy nã, Đánh quái xoay vòng thay thế slot hoặc chạy bổ trợ; Sàn đầu tư vẫn chỉ mở đúng 1 ngày cuối mùa.)*

#### Sự kiện chạy theo nhịp ngày/đêm & chu kỳ trăng
- **Boss đêm:** Diễn ra vào ban đêm (đã gộp thưởng tiền từ sự kiện Thần tài).
- **Hồi phục khi trăng tròn:** Giữ nguyên theo pha trăng tròn.

---

## 3. Hệ thống Level (1 – 9999) & mở khóa Shop

- **Giới hạn cấp:** LV `1` – `9999`.
- **Chỉ số:** Mỗi **10 LV** mới đạt lần đầu cộng **1 điểm kỹ năng** (lưu `lv::maxlv`, chống chết tụt cấp cày lại), tự chọn cộng vào 1 trong 6 chỉ số trong `/capdo` (Trái: +1, Phải: +5, Shift+Trái: Tất cả). **Bỏ lệnh `/tiemnang`** để gộp chung vào cơ chế LV này.
- **Cách tăng điểm LV:** Mọi hành động **kiếm tiền**, **tiêu tiền**, **nhận XP** đều cộng điểm tiến trình LV.
- **Mở khóa Shop:**
  - Mỗi LV mở khóa **1 item hoặc 1 bộ item** trong shop (ví dụ: bộ gỗ sồi, bộ gỗ vân sam, bộ trang trí gỗ anh đào, ...).
  - Điều kiện để mua (cần đủ cả 2):
    1. Đã **mở khóa LV** thích hợp.
    2. Đã **từng kiếm được block/item đó** trước đây.
- **Thưởng sau LV 999:** Từ sau LV `999`, cộng thêm **XP / tiền** cho người chơi.
- **Phạt khi chết:** Mỗi lần chết bị **trừ ngẫu nhiên nhẹ một vài cấp** để người chơi cày lại, **nhưng KHÔNG mất điểm kỹ năng / chỉ số**.

---

## 4. Nguồn sức mạnh, trang bị & bùa

- **Nguồn sức mạnh chính:** Tập trung vào **LV**, **độ nâng cấp vũ khí / giáp / công cụ**, **bùa**, ...
- **Rèn + Tinh luyện (đã gộp chung):**
  - Không còn đập item phẩm chất.
  - Nâng cấp trực tiếp **giáp, vũ khí** (và công cụ) bằng nguyên liệu: **sắt, vàng, kim cương, netherite, sao nether (Nether Star)**.
  - Cấp nâng cấp tối đa: **`+999`**.
- **Bùa:**
  - Bổ sung **bùa x2 điểm LV**.
  - **Không cộng dồn / không dùng đồng thời:** Dùng bùa mới sẽ **mất hiệu ứng bùa cũ** (ghi đè).

---

## 5. Kinh tế, cửa hàng & tính năng giữ lại

- **Gộp lệnh / giao diện:** Gộp chung **Vòng quay**, **Shop bí ẩn**, **Chợ đen** để tránh quá nhiều lệnh rời rạc.
- **Thay thế item phẩm chất:** Bỏ hẳn các item phẩm chất, thay bằng việc **cộng tiền trực tiếp vào tài khoản**.
- **Đổi tên:** **Xổ số** → **Hòm quà bí ẩn** (tránh liên quan vấn đề nhạy cảm).
- **Bán nhanh:**
  - Chỉ mở khóa khi đạt **LV cao** và sở hữu **công cụ mạnh**.
  - Chỉ cho phép bán khi có **quá 1 stack cùng loại** (`> 64` item cùng loại).
- **Sàn đầu tư (giữ lại, thu gọn):**
  - Chỉ mở vào **cuối mùa**.
  - Giảm số lượng còn **3 mã**.
  - Giới hạn giao dịch trong **1 ngày**.
- **Boss đêm:**
  - Gộp phần thưởng tiền từ sự kiện Thần tài cũ vào Boss đêm.
  - Điều chỉnh **DMG và HP** phù hợp theo **số lượng người chơi đang có trong server**.
- **Kiến thiết (giữ lại):** Buff **giảm độ đói**, **đào nhanh**, **tăng tốc độ**.
- **Truy nã (giữ lại).**
- **Hồi phục khi trăng tròn (giữ lại).**

---

## 6. Tổng hợp các mục loại bỏ / gộp / đổi tên

| Tính năng cũ | Trạng thái | Ghi chú |
| :--- | :--- | :--- |
| Thưởng tuần | **Bỏ** | Broadcast chuyển mùa chỉ hiện đúng 1 lần |
| Lệnh `/tiemnang` | **Gộp** | Gộp vào hệ thống LV `1 – 9999` (mỗi LV +1 chỉ số) |
| Vòng quay / Shop bí ẩn / Chợ đen | **Gộp** | Gom chung tránh quá nhiều lệnh |
| Rèn & Tinh luyện | **Gộp & làm lại** | Nâng cấp giáp/vũ khí bằng sắt, vàng, kim cương, netherite, sao nether tối đa `+999` |
| Item phẩm chất | **Bỏ** | Cộng tiền trực tiếp vào tài khoản |
| Sự kiện May rủi | **Bỏ** | — |
| Chức năng May rủi random effect | **Bỏ** | — |
| Sự kiện Thần tài | **Bỏ / Gộp** | Phần thưởng tiền gộp chung vào **Boss đêm** |
| Supply Drop | **Bỏ** | — |
| Xổ số | **Đổi tên** | Đổi thành **Hòm quà bí ẩn** |

---

## 7. Lưu trữ dữ liệu (Variables)

- **Yêu cầu:** Lưu trữ biến số bằng **SQLite**.

> [!IMPORTANT]
> **Lưu ý kỹ thuật từ cấu hình server hiện tại:** `plugins/Skript/config.sk` trên bản `Skript-2.17.2.jar` chỉ còn hỗ trợ `type: CSV` hoặc `disabled` (dù comment cũ ở dòng 336 vẫn nhắc tới SQLite / `.db`). Khi triển khai SQLite thực tế, cần dùng addon hỗ trợ SQLite tương thích với Skript 2.17.2 hoặc viết module plugin Java kết nối SQLite qua JDBC.

---

## 8. Các thông số cần chốt khi bắt tay code

- [ ] Công thức điểm tiến trình lên LV (`1 → 9999`) từ kiếm tiền / tiêu tiền / nhận XP và mức phạt trừ cấp khi chết.
- [ ] Danh sách LV mở khóa từng item / bộ item trong shop và cơ chế ghi nhận "đã từng kiếm được block/item".
- [ ] Mức thưởng XP/tiền cụ thể sau LV `999`.
- [ ] Bảng chi phí nguyên liệu (sắt, vàng, kim cương, netherite, sao nether) và chỉ số cộng thêm từ `+1` đến `+999`.
- [ ] Công thức scale HP/DMG và bảng thưởng tiền của **Boss đêm** theo số người chơi online.
- [ ] Danh sách đầy đủ các loại bùa (ngoài bùa x2 điểm LV) và thời hạn mỗi bùa.
- [ ] Mốc LV + yêu cầu công cụ mạnh để mở khóa **Bán nhanh**.
- [ ] Danh sách biome ngoại lệ cho buff/debuff 4 mùa và tỷ lệ xuất hiện sự kiện chính xác từng mùa.
- [ ] Chốt phương án lịch chu kỳ 8 ngày (khuyến nghị hay đầy đủ 3 sự kiện 2 ngày) và chi tiết 3 mã **Sàn đầu tư**.
- [ ] Thiết kế schema bảng **SQLite** và công nghệ kết nối (addon Skript hay plugin Java riêng).

---

## 9. Trạng thái hiện thực (đã tạo mã nguồn)

- **Plugin lưu trữ SQLite:** [SmpSqliteDB.jar](file:///c:/GitHub%20Project/SMP%20server%202/plugins/SmpSqliteDB.jar) (mã nguồn tại `tools/SmpSqliteDB/`), lưu database tại `plugins/SmpSqliteDB/smp_data.db` (chế độ WAL, dùng `sqlite-jdbc-3.49.1.0.jar` đi kèm Paper). Lệnh quản trị: `/smpdb status | count | get | set | del | keys | logs`.
- **Bộ 35 Skript đã tách riêng theo từng chức năng trong `plugins/Skript/scripts/` (dễ debug, reload từng file bằng `/sk reload <thư_mục>/<tên_file>.sk`, tắt tạm bằng tiền tố `-`):**
  - `01_core/` — `sqlite_db.sk`, `core_utils.sk`, `core_economy.sk`, `core_anti_afk.sk`, `core_world_safety.sk`.
  - `02_seasons/` — `seasons_core.sk`, `seasons_effects.sk`, `seasons_gui.sk` (`/4mua`, `/mua`).
  - `03_events/` — `event_names.sk` (kho tên sự kiện ngẫu nhiên), `event_scheduler.sk`, `event_hub_gui.sk` (`/sukien`), `event_admin_gui.sk` (`/eventmanager`), `event_activity_common.sk`, `event_mining.sk`, `event_harvest.sk`, `event_fishing.sk` (Giỏ Cá Ảo SQLite 3 bảng `cauca_bag`/`cauca_dex`/`cauca_stats`, lệnh duy nhất `/cauca` 4 hàng, đã bỏ `/banca`, `/kylucca`, `/cathuthach`), `event_combat.sk`, `event_trading.sk`, `event_alchemy.sk`, `event_builders_day.sk` (`/kienthiet`), `event_bounty.sk` (`/truyna`).
  - `04_level_shop/` — `level_system.sk`, `level_gui.sk` (`/capdo`, `/tiemnang`), `shop_discovery.sk`, `shop_unlock_gui.sk` (`/shopcap`, mở khóa mua trực tiếp trong `EconomyShopGUI` `/shop` qua `SmpSqliteDB.jar`, cấu hình tại `plugins/SmpSqliteDB/shop_unlocks.yml`).
  - `05_upgrade_charms/` — `upgrade_forge.sk` (`/ren`, `/tinhluyen`, `/nangcap`), `charms.sk` (`/bua`), `vip_items.sk` (`/vipitem` admin: 4 vũ khí + 6 công cụ `[VIP]` & bảo vệ đe), `vip_tools.sk`, `vip_weapons.sk`.
  - `06_special_shop/` — `cho_hub.sk` (`/cho`), `cho_wheel.sk`, `cho_mystery_shop.sk`, `cho_black_market.sk`, `mystery_box.sk` (`/homqua`, `/xoso`).
  - `07_boss_market_sell/` — `night_boss.sk` (`/bossdem`), `stock_market.sk` (`/chungkhoan`, `/ck` — 6 mã `GO`, `THEP`, `DAQUY`, `VAILUA`, `THUCPHAM`, `THUOC`, mở 6/8 ngày đầu mùa 06:00–18:00, nhịp 90s, T+1, tin tức/tin đồn, escrow `/ck nhantien`), `quick_sell.sk` (`/bannhanh`).
  - `08_ui/` — `scoreboard_hud.sk` (`/sb`, `/scoreboard`), `virtual_bag.sk` (Kho Nhận Thưởng / Túi Đồ Ảo 1 chiều `/tui`, `/kho` — SQLite `tui_mailbox` & `tui_virtual`, tab Vật Phẩm Ảo, lối tắt `/cauca`, hàm phát đồ an toàn `vqGiveItemSafe`).
  - `09_admin/` — `admin_economy.sk` (`/ecoadmin`, `/kinhte`, `/dongtien` — chỉ admin: thống kê IN/OUT lãi lỗ theo kỳ, lưu SQLite, chỉnh & tự tối ưu hệ số GIÁ / THƯỞNG).
- **Cần kiểm tra trực tiếp trên server:** chạy restart server (để nạp `SmpSqliteDB.jar`) rồi kiểm tra console thấy `All scripts loaded without errors.` (nếu cần, tắt mục `scoreboard` trong `plugins/TAB/config.yml` để tránh xung đột với `/sb`).
