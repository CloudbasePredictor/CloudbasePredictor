package com.cloudbasepredictor.web.i18n

import com.cloudbasepredictor.ui.favorites.FavoritesShareStrings

/** The windows that share the favorites as a link and add the places of one. */
data class WebFavoritesShareStrings(
    val share: FavoritesShareStrings,
    val copyLink: String,
    val linkCopied: String,
    /** The browser refused to put the link on the clipboard. */
    val linkNotCopied: String,
    val openInAndroidApp: String,
)

internal val englishFavoritesShareStrings = WebFavoritesShareStrings(
    share = FavoritesShareStrings(
        shareFavorites = "Share favorites",
        shareNote = "Send the link to your other device or to another pilot. " +
            "It holds the names and coordinates of your favorites.",
        shareLink = "Share link",
        showQrCode = "Show QR code",
        hideQrCode = "Hide QR code",
        qrCodeNote = "Scan it with the camera of another phone.",
        qrCodeTooLarge = "Too many places for a QR code. Share the link instead.",
        qrCodeContentDescription = "QR code of the link",
        addFavorites = "Add favorites",
        fromLink = "Places from a link",
        addSelected = "Add selected (%s)",
        addPlace = "Add %s",
        showForecast = "Show forecast",
        alreadySaved = "Already saved",
        allAlreadySaved = "All places of this link are saved already.",
        incompleteLink = "This link is incomplete, so nothing was added. Ask for the link again.",
        close = "Close",
        cancel = "Cancel",
    ),
    copyLink = "Copy link",
    linkCopied = "Link copied",
    linkNotCopied = "Could not copy the link.",
    openInAndroidApp = "Open in the Android app",
)

internal val germanFavoritesShareStrings = WebFavoritesShareStrings(
    share = FavoritesShareStrings(
        shareFavorites = "Favoriten teilen",
        shareNote = "Schick den Link an dein anderes Gerät oder an einen anderen Piloten. " +
            "Er enthält die Namen und Koordinaten deiner Favoriten.",
        shareLink = "Link teilen",
        showQrCode = "QR-Code zeigen",
        hideQrCode = "QR-Code ausblenden",
        qrCodeNote = "Scanne ihn mit der Kamera eines anderen Handys.",
        qrCodeTooLarge = "Zu viele Orte für einen QR-Code. Teile stattdessen den Link.",
        qrCodeContentDescription = "QR-Code des Links",
        addFavorites = "Favoriten hinzufügen",
        fromLink = "Orte aus einem Link",
        addSelected = "Ausgewählte hinzufügen (%s)",
        addPlace = "%s hinzufügen",
        showForecast = "Vorhersage anzeigen",
        alreadySaved = "Schon gespeichert",
        allAlreadySaved = "Alle Orte dieses Links sind schon gespeichert.",
        incompleteLink = "Dieser Link ist unvollständig, daher wurde nichts hinzugefügt. " +
            "Lass dir den Link noch einmal schicken.",
        close = "Schließen",
        cancel = "Abbrechen",
    ),
    copyLink = "Link kopieren",
    linkCopied = "Link kopiert",
    linkNotCopied = "Link konnte nicht kopiert werden.",
    openInAndroidApp = "In der Android-App öffnen",
)

internal val spanishFavoritesShareStrings = WebFavoritesShareStrings(
    share = FavoritesShareStrings(
        shareFavorites = "Compartir favoritos",
        shareNote = "Envía el enlace a tu otro dispositivo o a otro piloto. " +
            "Contiene los nombres y las coordenadas de tus favoritos.",
        shareLink = "Compartir enlace",
        showQrCode = "Mostrar código QR",
        hideQrCode = "Ocultar código QR",
        qrCodeNote = "Escanéalo con la cámara de otro teléfono.",
        qrCodeTooLarge = "Demasiados lugares para un código QR. Comparte mejor el enlace.",
        qrCodeContentDescription = "Código QR del enlace",
        addFavorites = "Añadir favoritos",
        fromLink = "Lugares de un enlace",
        addSelected = "Añadir seleccionados (%s)",
        addPlace = "Añadir %s",
        showForecast = "Ver pronóstico",
        alreadySaved = "Ya guardados",
        allAlreadySaved = "Todos los lugares de este enlace ya están guardados.",
        incompleteLink = "Este enlace está incompleto, así que no se añadió nada. Pide el enlace de nuevo.",
        close = "Cerrar",
        cancel = "Cancelar",
    ),
    copyLink = "Copiar enlace",
    linkCopied = "Enlace copiado",
    linkNotCopied = "No se pudo copiar el enlace.",
    openInAndroidApp = "Abrir en la app de Android",
)

internal val frenchFavoritesShareStrings = WebFavoritesShareStrings(
    share = FavoritesShareStrings(
        shareFavorites = "Partager les favoris",
        shareNote = "Envoyez le lien à votre autre appareil ou à un autre pilote. " +
            "Il contient les noms et les coordonnées de vos favoris.",
        shareLink = "Partager le lien",
        showQrCode = "Afficher le code QR",
        hideQrCode = "Masquer le code QR",
        qrCodeNote = "Scannez-le avec l'appareil photo d'un autre téléphone.",
        qrCodeTooLarge = "Trop de lieux pour un code QR. Partagez plutôt le lien.",
        qrCodeContentDescription = "Code QR du lien",
        addFavorites = "Ajouter des favoris",
        fromLink = "Lieux d'un lien",
        addSelected = "Ajouter la sélection (%s)",
        addPlace = "Ajouter %s",
        showForecast = "Voir les prévisions",
        alreadySaved = "Déjà enregistrés",
        allAlreadySaved = "Tous les lieux de ce lien sont déjà enregistrés.",
        incompleteLink = "Ce lien est incomplet, rien n’a donc été ajouté. Demandez à nouveau le lien.",
        close = "Fermer",
        cancel = "Annuler",
    ),
    copyLink = "Copier le lien",
    linkCopied = "Lien copié",
    linkNotCopied = "Impossible de copier le lien.",
    openInAndroidApp = "Ouvrir dans l'app Android",
)

internal val georgianFavoritesShareStrings = WebFavoritesShareStrings(
    share = FavoritesShareStrings(
        shareFavorites = "რჩეულების გაზიარება",
        shareNote = "გაუგზავნეთ ბმული თქვენს სხვა მოწყობილობას ან სხვა პილოტს. " +
            "მასში თქვენი რჩეული ადგილების სახელები და კოორდინატებია.",
        shareLink = "ბმულის გაზიარება",
        showQrCode = "QR კოდის ჩვენება",
        hideQrCode = "QR კოდის დამალვა",
        qrCodeNote = "დაასკანერეთ სხვა ტელეფონის კამერით.",
        qrCodeTooLarge = "QR კოდისთვის ძალიან ბევრი ადგილია. გააზიარეთ ბმული.",
        qrCodeContentDescription = "ბმულის QR კოდი",
        addFavorites = "რჩეულების დამატება",
        fromLink = "ადგილები ბმულიდან",
        addSelected = "არჩეულის დამატება (%s)",
        addPlace = "დამატება: %s",
        showForecast = "პროგნოზის ჩვენება",
        alreadySaved = "უკვე შენახულია",
        allAlreadySaved = "ამ ბმულის ყველა ადგილი უკვე შენახულია.",
        incompleteLink = "ეს ბმული არასრულია, ამიტომ არაფერი დაემატა. ბმული ხელახლა მოითხოვეთ.",
        close = "დახურვა",
        cancel = "გაუქმება",
    ),
    copyLink = "ბმულის კოპირება",
    linkCopied = "ბმული დაკოპირდა",
    linkNotCopied = "ბმული ვერ დაკოპირდა.",
    openInAndroidApp = "Android აპში გახსნა",
)

internal val portugueseFavoritesShareStrings = WebFavoritesShareStrings(
    share = FavoritesShareStrings(
        shareFavorites = "Partilhar favoritos",
        shareNote = "Envie a ligação para o seu outro dispositivo ou para outro piloto. " +
            "Contém os nomes e as coordenadas dos seus favoritos.",
        shareLink = "Partilhar ligação",
        showQrCode = "Mostrar código QR",
        hideQrCode = "Ocultar código QR",
        qrCodeNote = "Leia-o com a câmara de outro telemóvel.",
        qrCodeTooLarge = "Demasiados locais para um código QR. Partilhe antes a ligação.",
        qrCodeContentDescription = "Código QR da ligação",
        addFavorites = "Adicionar favoritos",
        fromLink = "Locais de uma ligação",
        addSelected = "Adicionar selecionados (%s)",
        addPlace = "Adicionar %s",
        showForecast = "Ver previsão",
        alreadySaved = "Já guardados",
        allAlreadySaved = "Todos os locais desta ligação já estão guardados.",
        incompleteLink = "Esta ligação está incompleta, por isso nada foi adicionado. Peça a ligação novamente.",
        close = "Fechar",
        cancel = "Cancelar",
    ),
    copyLink = "Copiar ligação",
    linkCopied = "Ligação copiada",
    linkNotCopied = "Não foi possível copiar a ligação.",
    openInAndroidApp = "Abrir na app Android",
)

internal val russianFavoritesShareStrings = WebFavoritesShareStrings(
    share = FavoritesShareStrings(
        shareFavorites = "Поделиться избранным",
        shareNote = "Отправьте ссылку на другое своё устройство или другому пилоту. " +
            "В ней названия и координаты ваших избранных мест.",
        shareLink = "Поделиться ссылкой",
        showQrCode = "Показать QR-код",
        hideQrCode = "Скрыть QR-код",
        qrCodeNote = "Отсканируйте его камерой другого телефона.",
        qrCodeTooLarge = "Слишком много мест для QR-кода. Поделитесь ссылкой.",
        qrCodeContentDescription = "QR-код ссылки",
        addFavorites = "Добавить в избранное",
        fromLink = "Места из ссылки",
        addSelected = "Добавить выбранные (%s)",
        addPlace = "Добавить %s",
        showForecast = "Показать прогноз",
        alreadySaved = "Уже сохранены",
        allAlreadySaved = "Все места из этой ссылки уже сохранены.",
        incompleteLink = "Ссылка неполная, поэтому ничего не добавлено. Попросите прислать её ещё раз.",
        close = "Закрыть",
        cancel = "Отмена",
    ),
    copyLink = "Копировать ссылку",
    linkCopied = "Ссылка скопирована",
    linkNotCopied = "Не удалось скопировать ссылку.",
    openInAndroidApp = "Открыть в приложении Android",
)

internal val thaiFavoritesShareStrings = WebFavoritesShareStrings(
    share = FavoritesShareStrings(
        shareFavorites = "แชร์รายการโปรด",
        shareNote = "ส่งลิงก์ไปยังอุปกรณ์อื่นของคุณหรือให้นักบินคนอื่น ลิงก์นี้มีชื่อและพิกัดของสถานที่โปรดของคุณ",
        shareLink = "แชร์ลิงก์",
        showQrCode = "แสดงคิวอาร์โค้ด",
        hideQrCode = "ซ่อนคิวอาร์โค้ด",
        qrCodeNote = "สแกนด้วยกล้องของโทรศัพท์เครื่องอื่น",
        qrCodeTooLarge = "สถานที่มากเกินไปสำหรับคิวอาร์โค้ด แชร์ลิงก์แทน",
        qrCodeContentDescription = "คิวอาร์โค้ดของลิงก์",
        addFavorites = "เพิ่มรายการโปรด",
        fromLink = "สถานที่จากลิงก์",
        addSelected = "เพิ่มที่เลือก (%s)",
        addPlace = "เพิ่ม %s",
        showForecast = "แสดงการพยากรณ์",
        alreadySaved = "บันทึกไว้แล้ว",
        allAlreadySaved = "สถานที่ทั้งหมดในลิงก์นี้บันทึกไว้แล้ว",
        incompleteLink = "ลิงก์นี้ไม่สมบูรณ์ จึงไม่ได้เพิ่มสถานที่ใด ขอลิงก์ใหม่อีกครั้ง",
        close = "ปิด",
        cancel = "ยกเลิก",
    ),
    copyLink = "คัดลอกลิงก์",
    linkCopied = "คัดลอกลิงก์แล้ว",
    linkNotCopied = "ไม่สามารถคัดลอกลิงก์ได้",
    openInAndroidApp = "เปิดในแอป Android",
)

internal val chineseFavoritesShareStrings = WebFavoritesShareStrings(
    share = FavoritesShareStrings(
        shareFavorites = "分享收藏",
        shareNote = "把链接发送到你的另一台设备或其他飞行员。链接包含你收藏地点的名称和坐标。",
        shareLink = "分享链接",
        showQrCode = "显示二维码",
        hideQrCode = "隐藏二维码",
        qrCodeNote = "用另一部手机的相机扫描。",
        qrCodeTooLarge = "地点太多，无法生成二维码。请改为分享链接。",
        qrCodeContentDescription = "链接的二维码",
        addFavorites = "添加收藏",
        fromLink = "来自链接的地点",
        addSelected = "添加所选 (%s)",
        addPlace = "添加 %s",
        showForecast = "显示预报",
        alreadySaved = "已保存",
        allAlreadySaved = "此链接中的所有地点都已保存。",
        incompleteLink = "此链接不完整，因此未添加任何地点。请重新索取链接。",
        close = "关闭",
        cancel = "取消",
    ),
    copyLink = "复制链接",
    linkCopied = "链接已复制",
    linkNotCopied = "无法复制链接。",
    openInAndroidApp = "在 Android 应用中打开",
)
