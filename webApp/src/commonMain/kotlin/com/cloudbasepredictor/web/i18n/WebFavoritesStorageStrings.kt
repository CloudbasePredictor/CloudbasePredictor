package com.cloudbasepredictor.web.i18n

/** The notice about where the favorites are stored. */
data class WebFavoritesStorageStrings(
    val title: String,
    val browserMayClear: String,
    val androidAppKeeps: String,
    val getAndroidApp: String,
    val ok: String = "OK",
)

internal val englishFavoritesStorageStrings = WebFavoritesStorageStrings(
    title = "Saved in this browser",
    browserMayClear = "Your browser may clear favorites, for example if you don't visit for a while.",
    androidAppKeeps = "The Android app keeps them on your phone and includes them in your Android backup.",
    getAndroidApp = "Get the Android app",
)

internal val germanFavoritesStorageStrings = WebFavoritesStorageStrings(
    title = "In diesem Browser gespeichert",
    browserMayClear = "Dein Browser kann Favoriten löschen, zum Beispiel wenn du die Seite länger nicht besuchst.",
    androidAppKeeps = "Die Android-App speichert sie auf deinem Handy und nimmt sie in dein Android-Backup auf.",
    getAndroidApp = "Android-App holen",
)

internal val spanishFavoritesStorageStrings = WebFavoritesStorageStrings(
    title = "Guardado en este navegador",
    browserMayClear = "Tu navegador puede borrar los favoritos, por ejemplo si pasas un tiempo sin entrar.",
    androidAppKeeps = "La app de Android los guarda en tu teléfono y los incluye " +
        "en tu copia de seguridad de Android.",
    getAndroidApp = "Obtener la app de Android",
    ok = "Aceptar",
)

internal val frenchFavoritesStorageStrings = WebFavoritesStorageStrings(
    title = "Enregistré dans ce navigateur",
    browserMayClear = "Votre navigateur peut effacer les favoris, par exemple " +
        "si vous ne venez pas pendant un certain temps.",
    androidAppKeeps = "L'application Android les garde sur votre téléphone et les inclut " +
        "dans votre sauvegarde Android.",
    getAndroidApp = "Obtenir l'application Android",
)

internal val portugueseFavoritesStorageStrings = WebFavoritesStorageStrings(
    title = "Guardado neste navegador",
    browserMayClear = "O seu navegador pode apagar os favoritos, por exemplo se estiver algum tempo sem entrar.",
    androidAppKeeps = "A app Android guarda-os no seu telemóvel e inclui-os na sua cópia de segurança do Android.",
    getAndroidApp = "Obter a app Android",
)

internal val russianFavoritesStorageStrings = WebFavoritesStorageStrings(
    title = "Сохранено в этом браузере",
    browserMayClear = "Браузер может удалить избранное, например если вы долго не заходите на сайт.",
    androidAppKeeps = "Приложение для Android хранит его на телефоне и включает в резервную копию Android.",
    getAndroidApp = "Скачать приложение для Android",
    ok = "ОК",
)

internal val georgianFavoritesStorageStrings = WebFavoritesStorageStrings(
    title = "შენახულია ამ ბრაუზერში",
    browserMayClear = "ბრაუზერმა შეიძლება წაშალოს რჩეულები, მაგალითად, თუ დიდხანს არ შემოხვალ საიტზე.",
    androidAppKeeps = "Android აპი მათ შენს ტელეფონში ინახავს და Android-ის სარეზერვო ასლში რთავს.",
    getAndroidApp = "Android აპის გადმოწერა",
    ok = "კარგი",
)

internal val thaiFavoritesStorageStrings = WebFavoritesStorageStrings(
    title = "บันทึกไว้ในเบราว์เซอร์นี้แล้ว",
    browserMayClear = "เบราว์เซอร์อาจลบรายการโปรด เช่น เมื่อคุณไม่ได้เข้าชมเป็นเวลานาน",
    androidAppKeeps = "แอป Android เก็บรายการโปรดไว้ในโทรศัพท์และรวมไว้ในข้อมูลสำรอง Android ของคุณ",
    getAndroidApp = "รับแอป Android",
    ok = "ตกลง",
)

internal val chineseFavoritesStorageStrings = WebFavoritesStorageStrings(
    title = "已保存在此浏览器中",
    browserMayClear = "浏览器可能会清除收藏，例如当你较长时间未访问时。",
    androidAppKeeps = "Android 应用会将收藏保存在你的手机上，并包含在你的 Android 备份中。",
    getAndroidApp = "获取 Android 应用",
    ok = "确定",
)
