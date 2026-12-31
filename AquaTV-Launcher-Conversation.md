# Lịch sử hội thoại xây dựng AquaTV-Launcher

---

## 1. Khởi tạo dự án & Build bản đầu tiên (`v1.0.0`)

### Người dùng
> Bạn giúp mình code 1 app apk chạy trên android tv làm luncher có các tính năng giống như app Projectivy-Launcher-v4.73-Premium apk trong thư mục kèm theo `@D:\Ca nhan\Launcher`, nhanh, nhẹ, gọn gàng và thêm tính năng hiển thị thời tiết. Xuất code và build file apk luôn nhé. thanks

### Trợ lý
Đã xây dựng hoàn chỉnh và build file APK bản đầu tiên (`AuraTV-Launcher-v1.0.0.apk`, ~859 KB) bằng thuần Kotlin + Android Views (không dùng thư viện nặng, bật R8 minify & resource shrinking):

- **Nhanh, nhẹ, gọn (0.84 MB, hỗ trợ Android TV 6.0 – 14 / API 23–34):**
  - Cache icon/banner trong RAM bằng `LruCache`, không quảng cáo.
- **Giao diện & thao tác kiểu Projectivy Launcher:**
  - Tự phân loại theo hàng ngang: **Yêu thích**, **Ứng dụng TV**, **Trò chơi**, **Ứng dụng cài ngoài (Sideload)**, và hỗ trợ **tạo danh mục tùy chỉnh**.
  - **Giữ nút OK** (hoặc nút Menu trên remote) trên ứng dụng để: ghim/bỏ Yêu thích, di chuyển, gán vào danh mục riêng, đặt tự động mở khi khởi động TV, ẩn ứng dụng, xem thông tin hoặc gỡ cài đặt.
  - **Ngăn kéo Cài đặt trượt bên phải** điều khiển 100% bằng D-Pad: chỉnh kích thước thẻ, bo góc, màu viền focus, ẩn/hiện tên app, đồng hồ 12h/24h & giây, ẩn/hiện từng hàng, quản lý ứng dụng ẩn, lối tắt đặt làm Launcher mặc định và cài đặt Android TV.
  - **Tìm kiếm & Tất cả ứng dụng** nhanh ngay trên thanh trên cùng.
- **Hình nền động:**
  - 7 chủ đề nền Gradient tối giản (Midnight Aurora, Deep Ocean, Carbon, Nebula, OLED Black...) + chế độ **Bing HD hàng ngày** tự tải ảnh 1080p miễn phí, có chỉnh độ tối phủ nền (Dim).
- **Tính năng Thời tiết (miễn phí, không cần API key):**
  - Hiển thị trên thanh trên cùng: biểu tượng thời tiết vector, nhiệt độ (°C/°F), tên thành phố và mô tả tiếng Việt (dùng **Open-Meteo** + tự định vị theo IP, có cache).
  - Nhấn vào ô Thời tiết để mở bảng **Dự báo 5 ngày**, xem độ ẩm, gió, cảm giác như, đổi °C/°F, chọn nhanh các thành phố Việt Nam hoặc tìm bất kỳ thành phố nào trên thế giới.

---

## 2. Đổi tên ứng dụng sang `AquaTV-Launcher` (`v1.0.0`)

### Người dùng
> đặt tên app AquaTV-Launcher

### Trợ lý
Đã đổi tên app sang **AquaTV-Launcher** (`application-label: AquaTV-Launcher`, `package: com.aquatv.launcher`), cập nhật giao diện cài đặt và build lại file `AquaTV-Launcher-v1.0.0.apk` (~859 KB), xóa file `AuraTV-Launcher-v1.0.0.apk` cũ.

---

## 3. Dọn gọn thanh trên cùng, chỉnh vị trí hàng đầu tiên & thêm Android TV Channels (`v1.0.1`)

### Người dùng
> Hai biểu tượng khoanh màu đỏ đang trùng tính năng, bỏ bớt 1 cái, Bỏ dòng chữ gạch chân màu vàng, cho phép chỉnh lên xuống dòng đầu tiên của thẻ ứng dụng, theo mũi tên xanh blue, cho hiển thị Android TV Home Screen Channels. *(kèm ảnh chụp màn hình)*

### Trợ lý
Đã cập nhật và build bản **AquaTV-Launcher v1.0.1** (~868 KB):

1. **Bỏ bớt 1 icon trùng tính năng:** Gỡ nút lưới 9 chấm (`btnAllApps`), chỉ giữ lại 3 nút ở góc trên trái.
2. **Bỏ dòng chữ gợi ý:** Xóa dòng `"Giữ OK trên ứng dụng để tùy chỉnh"` trên thanh trên cùng.
3. **Chỉnh lên/xuống dòng đầu tiên của thẻ ứng dụng:** Thêm 2 nút **Đẩy dòng đầu tiên xuống ↓** và **Kéo dòng đầu tiên lên ↑** (`0dp` – `312dp`, mỗi bước `24dp`) trong *Cài đặt -> Giao diện & Thẻ ứng dụng*, trượt trực tiếp theo thời gian thực.
4. **Hiển thị Android TV Home Screen Channels:** Đọc **Watch Next (Xem tiếp)** và **Preview Channels** (YouTube, SmartTube, Netflix, Plex, FPT Play...), tải ảnh poster nền bằng `LruCache`, kèm mục quản lý trong *Cài đặt -> Kênh Android TV*.

---

## 4. Hỏi về hiệu ứng lượn sóng kiểu Projectivy Launcher

### Người dùng
> Bạn có tạo hiệu ứng khi chuyển giữa các thẻ theo kiểu lượn sóng như của projectivy launcher chưa?

### Trợ lý
Trả lời rõ là bản `v1.0.1` chưa có hiệu ứng lượn sóng (mới phóng to nhẹ thẻ đang chọn `1.09x`), giải thích cơ chế hiệu ứng **Wave / Dock Zoom** (thẻ đang chọn phóng to + nhô lên với `OvershootInterpolator`, 2 thẻ liền kề trái/phải cũng nhô lên tạo đường cong hình sóng, tự căn giữa mượt, kèm nút bật/tắt trong Cài đặt) và hỏi người dùng có muốn thêm vào bản `v1.0.2` không.

---

## 5. Thêm hiệu ứng lượn sóng (`v1.0.2`)

### Người dùng
> Tạo luôn đi nhé.

### Trợ lý
Đã thêm hiệu ứng lượn sóng (`WaveFocusHelper.kt`) cho cả thẻ Ứng dụng & thẻ Android TV Channels và build bản **AquaTV-Launcher v1.0.2** (~869 KB):

- Thẻ đang chọn (`dist = 0`): phóng to `1.11x`, nhô cao `-10dp` với `OvershootInterpolator`, nổi trên cùng (`z = 16`).
- 2 thẻ kế bên (`dist = 1`): phóng `1.045x`, nhô `-4.5dp`.
- 2 thẻ kế tiếp (`dist = 2`): phóng `1.015x`, nhô `-1.5dp`; thẻ xa hơn hạ sáng nhẹ (`alpha 0.84`).
- Khi rời hàng lên/xuống, toàn bộ hàng cũ tự hạ phẳng mượt mà; tự căn giữa mượt thẻ đang chọn.
- Thêm nút **Bật/Tắt Hiệu ứng lượn sóng (Wave)** trong *Cài đặt -> Giao diện & Thẻ ứng dụng* (mặc định BẬT).

---

## 6. Bỏ nút hình nền, bật/tắt tiêu đề danh mục & khóa ứng dụng bằng remote (`v1.0.3`)

### Người dùng
> Bỏ biểu tượng khoanh đỏ, cho thêm tùy chọn bật tắt tiêu đề khoanh vàng ở trong cài đặt, thêm tính năng khóa các ứng dụng không cho mở bằng các phím điều hướng hoặc số trên remote. Thanks *(kèm ảnh chụp màn hình)*

### Trợ lý
Đã hoàn tất cả 3 yêu cầu và build bản **AquaTV-Launcher v1.0.3** (~877 KB):

1. **Bỏ biểu tượng hình nền trên thanh trên cùng:** Gỡ nút `btnWallpaper` (góc trên trái chỉ còn Tìm kiếm và Cài đặt).
2. **Tùy chọn bật/tắt tiêu đề danh mục:** Thêm mục **Hiển thị tiêu đề danh mục** (`BẬT` / `TẮT`) trong *Cài đặt -> Giao diện & Thẻ ứng dụng*.
3. **Khóa ứng dụng bằng phím điều hướng hoặc phím số trên remote:**
   - Đặt mật khẩu **4 phím bất kỳ** bằng phím điều hướng (`↑ ↓ ← →`) hoặc phím số (`0–9`) trên remote (có thể kết hợp cả hai).
   - Có thể khóa nhanh bằng cách **giữ nút OK** trên ứng dụng, hoặc quản lý tập trung trong *Cài đặt -> Khóa ứng dụng (Remote PIN)*.
   - Ứng dụng bị khóa hiển thị biểu tượng ổ khóa nhỏ ở góc trên phải; khi mở từ màn hình chính, mục Tìm kiếm hay Android TV Channels đều yêu cầu nhập đúng mã 4 phím.

---

## 7. Sửa lỗi Android TV Channels, thu nhỏ lưới Tìm kiếm & tinh chỉnh khung chọn (`v1.0.4`)

### Người dùng
> 1. Kênh Android TV chanels chưa hiên thị được, không cập được nội dung từ các ứng dụng TV, không đọc được kênh từ các ứng dụng. Đã chạy trên Android TV và không thấy vị trí nào cấp quyền đọc kênh. 2. Trong mục tìm kiếm hiện các icon ứng dùng to chồng lên nhau trên TV -> giảm về 2/3. 3. Khi điều hướng chọn ứng dụng giữ màn hình chính, khung vùng chọn không khớp với biểu tượng ứng dụng, nằm chồng lên mất thẩm mỹ, -> làm kiểu khác thẩm mỹ hơn, hay là bỏ luôn vì đã có hiệu ứng lượn sóng.

### Trợ lý
Đã khắc phục cả 3 vấn đề và build bản **AquaTV-Launcher v1.0.4** (~879 KB):

1. **Sửa lỗi Android TV Home Screen Channels & bổ sung cấp quyền:**
   - Nguyên nhân: `TvProvider` chặn mọi truy vấn có mệnh đề SQL `selection` (`"type = ?"`, `"channel_id = ?"`) từ launcher bên thứ ba.
   - Đã sửa: dùng `TvContract.Channels.CONTENT_URI` và `content://android.media.tv/preview_program?channel=<id>` với `selection = null`, lọc dữ liệu bằng Kotlin; bổ sung nút **Cấp quyền đọc kênh Android TV** và hiển thị rõ trạng thái kênh trong *Cài đặt -> Kênh Android TV*.
2. **Thu nhỏ thẻ trong mục Tìm kiếm xuống 2/3:**
   - Giảm kích thước thẻ & icon xuống `0.66x`, xếp lưới **4 cột** với khoảng cách đều và tắt hiệu ứng đẩy ngang trong lưới để không chồng lấn.
3. **Bỏ khung viền chọn bị chồng lấn:**
   - Bỏ `padding="2.5dp"` gây lệch khung trên thẻ; mặc định tắt khung viền để chỉ dùng hiệu ứng lượn sóng + đổ bóng nổi, kèm tùy chọn bật lại trong *Cài đặt -> Giao diện*.

---

## 8. Ghi chú các đoạn code thay đổi trong `v1.0.4`

### Người dùng
> Bạn comment vào code những đoạn bạn thay đổi so với bản cũ để mình biết với nhé. thanks

### Trợ lý
Đã thêm ghi chú **`// [v1.0.4]`** và **`<!-- [v1.0.4] -->`** trực tiếp ngay trên tất cả các đoạn code thay đổi trong 7 file (`TvChannelRepository.kt`, `MainActivity.kt`, `AppCardAdapter.kt`, `ChannelCardAdapter.kt`, `LauncherPrefs.kt`, `item_app_card.xml`, `item_channel_card.xml`).

---

## 9. Sắp xếp giữ & di chuyển ứng dụng, khóa focus Cài đặt, sắp xếp kênh, icon LAN, Hỗ trợ tiếp cận & viền động (`v1.0.5`)

### Người dùng
> Hiện, 1. Muốn di chuyển các ứng dụng trên channel ứng dựng thì phải di chuyển từng lần -> mất thời gian, bạn sửa lại cho mình chọn di chuyển thì giữ ứng dụng và di chuyển đến nơi mong muốn; 2. Trong setting khi di chuyển trỏ đến cuối hàng thì bị nhảy trỏ ra ngoài màn hình chính, tương tự từ màn hình chính nhảy trỏ vào mục setting đang bạn, bạn fix lại nhé; 3. chưa di chuyển thay đổi được vị trí các home screen channels; 4. Biểu tượng wifi chưa chuyển thàn lan khi kết nối lan thay wifi; 5. chưa bật được hỗ trợ tiếp cận -> launcher trở về launcher gốc. 6. Mình muốn thêm hiệu ứng viền quanh Icon ứng dụng hay thẻ của home screen channels. Bạn fix và comment vào code những đoạn bạn thay đổi so với bản cũ để mình biết với nhé. thanks

### Trợ lý
Đã hoàn tất cả 6 yêu cầu, ghi chú đầy đủ **`// [v1.0.5]`** / **`<!-- [v1.0.5] -->`** trên từng đoạn thay đổi và build bản **AquaTV-Launcher v1.0.5** (~886 KB):

1. **Giữ & Di chuyển ứng dụng liên tục (`◄ ►`):**
   - Giữ OK trên ứng dụng -> chọn **Sắp xếp vị trí (Giữ & Di chuyển ◄ ►)** -> thẻ nổi viền vàng cam + hiện banner hướng dẫn phía dưới; bấm `◄` / `►` liên tục để kéo ứng dụng đến đúng vị trí rồi bấm **OK** hoặc **Back** để lưu.
2. **Khóa trỏ focus 2 chiều giữa Cài đặt & Màn hình chính:**
   - Khi mở Cài đặt: chặn `mainContent` nhận focus (`FOCUS_BLOCK_DESCENDANTS`) + chặn phím `▲` ở đầu, `▼` ở cuối và `◄ ►` trong `SettingsAdapter.kt`.
   - Khi đóng Cài đặt: khóa `settingsOverlay` bằng `FOCUS_BLOCK_DESCENDANTS` để trỏ màn hình chính không nhảy vào drawer ẩn.
3. **Di chuyển vị trí các hàng Android TV Home Screen Channels:**
   - Hỗ trợ **giữ OK** trực tiếp trên thẻ kênh ngoài màn hình chính hoặc nhấn vào kênh trong *Cài đặt -> Kênh Android TV* để **Đưa lên trên ↑**, **Đưa xuống dưới ↓**, **Đưa lên đầu** hoặc **Ẩn/Hiện**.
4. **Tự đổi biểu tượng Wi-Fi sang LAN (Ethernet):**
   - Kiểm tra `NetworkCapabilities.TRANSPORT_ETHERNET` để tự động hiển thị icon mạng dây (`ic_ethernet.xml`) thay cho Wi-Fi.
5. **Dịch vụ Hỗ trợ tiếp cận (Accessibility) ghi đè Launcher gốc:**
   - Đăng ký `AquaAccessibilityService.kt` + `accessibility_service_config.xml` trong `AndroidManifest.xml`.
   - Thêm mục **Bật Hỗ trợ tiếp cận (Accessibility)** và công tắc **Ghi đè Launcher gốc (Bắt nút Home)** trong *Cài đặt -> Hệ thống*.
6. **Hiệu ứng viền động quanh thẻ Ứng dụng & thẻ Home Screen Channels:**
   - Tạo `FocusBorderView.kt` hỗ trợ 4 kiểu chọn trong *Cài đặt -> Giao diện & Thẻ ứng dụng -> Hiệu ứng viền quanh thẻ*: **Phát sáng động (Pulse)** *(mặc định)*, **Cầu vồng xoay (RGB Aurora)**, **Viền mỏng tĩnh**, hoặc **Tắt viền**.

---

## 10. Xuất hội thoại ra file Markdown

### Người dùng
> Bạn xuất hội thoại này ra file .md giúp mình nhé.

### Trợ lý
Đã xuất toàn bộ lịch sử hội thoại ra file `D:\Ca nhan\Launcher\AquaTV-Launcher-Conversation.md`.
