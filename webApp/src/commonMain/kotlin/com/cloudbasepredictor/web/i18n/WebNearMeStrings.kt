package com.cloudbasepredictor.web.i18n

import com.cloudbasepredictor.ui.places.NearMeTexts

/*
 * The "My location" card of Near me in the browser. The browser cannot open its own settings, so a refusal
 * says where to allow the location and offers to try again.
 */

internal val englishNearMeTexts = NearMeTexts(
    title = "My location",
    asking = "Allow the location in the question of your browser to see where you are.",
    waiting = "Finding your location…",
    timedOut = "No location yet. Check that location is turned on, then try again.",
    denied = "This site may not use your location. Allow it in the site settings of your browser, then try again.",
    showForecast = "Show forecast",
    retry = "Try again",
    openSettings = null,
)

internal val germanNearMeTexts = NearMeTexts(
    title = "Mein Standort",
    asking = "Erlaube den Standort in der Frage deines Browsers, um zu sehen, wo du bist.",
    waiting = "Dein Standort wird ermittelt…",
    timedOut = "Noch kein Standort. Prüfe, ob der Standort eingeschaltet ist, und versuche es noch einmal.",
    denied = "Diese Seite darf deinen Standort nicht verwenden. Erlaube ihn in den Website-Einstellungen " +
        "deines Browsers und versuche es dann noch einmal.",
    showForecast = "Vorhersage anzeigen",
    retry = "Noch einmal",
    openSettings = null,
)

internal val spanishNearMeTexts = NearMeTexts(
    title = "Mi ubicación",
    asking = "Permite la ubicación en la pregunta de tu navegador para ver dónde estás.",
    waiting = "Buscando tu ubicación…",
    timedOut = "Todavía no hay ubicación. Comprueba que la ubicación esté activada y vuelve a intentarlo.",
    denied = "Este sitio no puede usar tu ubicación. Permítela en la configuración del sitio de tu navegador " +
        "y vuelve a intentarlo.",
    showForecast = "Ver pronóstico",
    retry = "Volver a intentar",
    openSettings = null,
)

internal val frenchNearMeTexts = NearMeTexts(
    title = "Ma position",
    asking = "Autorisez la localisation dans la question de votre navigateur pour voir où vous êtes.",
    waiting = "Recherche de votre position…",
    timedOut = "Pas encore de position. Vérifiez que la localisation est activée, puis réessayez.",
    denied = "Ce site ne peut pas utiliser votre position. Autorisez-la dans les paramètres du site de votre " +
        "navigateur, puis réessayez.",
    showForecast = "Voir les prévisions",
    retry = "Réessayer",
    openSettings = null,
)

internal val portugueseNearMeTexts = NearMeTexts(
    title = "A minha localização",
    asking = "Permita a localização na pergunta do seu navegador para ver onde está.",
    waiting = "A procurar a sua localização…",
    timedOut = "Ainda sem localização. Verifique se a localização está ativada e tente novamente.",
    denied = "Este site não pode usar a sua localização. Permita-a nas definições do site do seu navegador " +
        "e tente novamente.",
    showForecast = "Ver previsão",
    retry = "Tentar novamente",
    openSettings = null,
)

internal val russianNearMeTexts = NearMeTexts(
    title = "Моё местоположение",
    asking = "Разрешите доступ к местоположению в запросе браузера, чтобы увидеть, где вы.",
    waiting = "Определение вашего местоположения…",
    timedOut = "Местоположение пока не определено. Проверьте, что геолокация включена, и попробуйте снова.",
    denied = "Этому сайту запрещено использовать ваше местоположение. Разрешите его в настройках сайта " +
        "в браузере и попробуйте снова.",
    showForecast = "Показать прогноз",
    retry = "Попробовать снова",
    openSettings = null,
)

internal val georgianNearMeTexts = NearMeTexts(
    title = "ჩემი მდებარეობა",
    asking = "დაუშვით მდებარეობა ბრაუზერის შეკითხვაში, რომ ნახოთ, სად ხართ.",
    waiting = "მიმდინარეობს შენი მდებარეობის მოძებნა…",
    timedOut = "მდებარეობა ჯერ არ არის. შეამოწმეთ, ჩართულია თუ არა მდებარეობა, და სცადეთ ხელახლა.",
    denied = "ამ საიტს არ შეუძლია თქვენი მდებარეობის გამოყენება. დაუშვით ის ბრაუზერის საიტის " +
        "პარამეტრებში და სცადეთ ხელახლა.",
    showForecast = "პროგნოზის ჩვენება",
    retry = "ხელახლა ცდა",
    openSettings = null,
)

internal val thaiNearMeTexts = NearMeTexts(
    title = "ตำแหน่งของฉัน",
    asking = "อนุญาตตำแหน่งในคำถามของเบราว์เซอร์เพื่อดูว่าคุณอยู่ที่ไหน",
    waiting = "กำลังค้นหาตำแหน่งของคุณ…",
    timedOut = "ยังไม่ได้ตำแหน่ง ตรวจสอบว่าเปิดตำแหน่งอยู่ แล้วลองอีกครั้ง",
    denied = "เว็บไซต์นี้ไม่ได้รับอนุญาตให้ใช้ตำแหน่งของคุณ อนุญาตในการตั้งค่าเว็บไซต์ของเบราว์เซอร์ แล้วลองอีกครั้ง",
    showForecast = "แสดงการพยากรณ์",
    retry = "ลองอีกครั้ง",
    openSettings = null,
)

internal val chineseNearMeTexts = NearMeTexts(
    title = "我的位置",
    asking = "请在浏览器的询问中允许使用位置，以查看你所在的地方。",
    waiting = "正在查找你的位置…",
    timedOut = "尚未获得位置。请检查位置服务是否已开启，然后重试。",
    denied = "此网站无法使用你的位置。请在浏览器的网站设置中允许，然后重试。",
    showForecast = "显示预报",
    retry = "重试",
    openSettings = null,
)
