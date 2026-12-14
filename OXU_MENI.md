# J.A.R.V.I.S. — Android üçün şəxsi köməkçi

## Nə edə bilir
| Deyin | Jarvis nə edir |
|---|---|
| "Jarvis" | Arxa planda oyanır, ekran kilidli olsa belə |
| "Anama zəng et" | Kontaktı tapır və zəng edir |
| "Əliyə WhatsApp-da yaz ki, gecikirəm" | Mesajı yazır və göndərir |
| "Mənə sadə köstəbək oyunu hazırla" | Oyunu özü yazır və dərhal açır |
| "Köstəbək oyununu aç" | Əvvəl yaratdığı oyunu yenidən açır |
| "Tarkan qoş" / "musiqi qoş" | Musiqi qoşur (Spotify, YouTube Music və s.) |
| "Pişik videoları göstər" | YouTube-da axtarıb açır |
| "Video çək" / "şəkil çək" | Kameranı açır |
| "Instagram-ı aç" | İstənilən proqramı açır |
| "Sabah 7-yə zəngli saat qur" | Zəngli saat qurur |
| "Fənəri yandır" | Fənəri yandırır |
| İstənilən sual | Gemini ilə ağıllı cavab verir |

## 1. Pulsuz açar (bir dəfəlik, kart tələb olunmur)
Jarvis-in "beyni" Google Gemini-dir. Pulsuz plan ilə işləyir:
1. https://aistudio.google.com/apikey saytına Google hesabınızla daxil olun.
2. **"Create API key"** düyməsinə basın və açarı kopyalayın.
3. **Ödəniş (billing) əlavə ETMƏYİN.** Belə olanda heç vaxt pul tutulmur.
   Limit dolsa, Jarvis sadəcə "bir dəqiqə sonra yenidən deyin" deyəcək.

"Jarvis" sözünü eşitmək üçün açar lazım deyil. Bunu pulsuz və açıq mənbəli
**Vosk** edir: internetsiz işləyir, ilk dəfə ~40 MB model özü yüklənir.

## 2. Telefona yükləmək
1. Kompüterə **Android Studio** yükləyin: https://developer.android.com/studio
2. Android Studio-da **File → Open** seçin və bu `Jarvis` qovluğunu açın.
   Gradle Sync bitənə qədər gözləyin. İlk dəfə bir neçə dəqiqə çəkir.
   Versiyanı yeniləmək təklif olunsa, qəbul edə bilərsiniz.
3. Telefonda: **Ayarlar → Telefon haqqında → "Build nömrəsi"** üzərinə 7 dəfə basın.
   Sonra **Developer options → USB debugging** seçimini aktiv edin.
4. Telefonu USB ilə kompüterə qoşun, yuxarıdakı yaşıl ▶ **Run** düyməsinə basın.

## 3. İlk açılış
1. Bütün icazələri verin: mikrofon, zəng, kontaktlar, bildirişlər.
2. ⚙ düyməsinə basın, Gemini açarını daxil edin və yadda saxlayın.
3. **"Daim hazır ol"** düyməsini açın. "Digər proqramların üzərində göstər" icazəsini verin.
4. **WhatsApp-da avtomatik göndərmək üçün:** ⚙ → "WhatsApp avtomatik göndərmə" → Jarvis → aktiv edin.
   Bunu etməsəniz, Jarvis mesajı yazır, "Göndər" düyməsini isə siz basırsınız.
5. **Vacib:** Ayarlar → Proqramlar → Jarvis → Batareya → **"Məhdudiyyətsiz"** seçin.
   Yoxsa Xiaomi, Samsung və digər telefonlar Jarvis-i arxa planda söndürə bilər.

## Qeydlər
- Səs tanıma Google vasitəsilə işləyir və internet tələb edir.
- Telefonunuzda Azərbaycan dilində səs yoxdursa, Jarvis türk səsi ilə danışacaq.
  Azərbaycan səsi üçün **RHVoice** proqramını quraşdırıb onu əsas səs mühərriki seçə bilərsiniz.
- "Jarvis" oyanma sözü ingiliscə tələffüzlə ("Carvis") daha yaxşı tanınır.
- Açarınız yalnız telefonunuzda saxlanılır.
- Pulsuz planda Google dediklərinizi öz sistemlərini yaxşılaşdırmaq üçün istifadə edə bilər.
  Ona görə Jarvis-ə şifrə, kart nömrəsi və digər gizli məlumatlar deməyin.
- Model adı dəyişsə, ⚙ ayarlarında "Model" sahəsinə yenisini yaza bilərsiniz.

## Növbəti addım
- Yalnız sizin səsinizi tanımaq (pulsuz səs barmaq izi)
- Iron Man üslubunda animasiyalı interfeys (dairəvi "arc reactor")
