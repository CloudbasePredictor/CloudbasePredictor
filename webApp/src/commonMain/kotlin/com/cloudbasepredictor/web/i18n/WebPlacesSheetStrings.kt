package com.cloudbasepredictor.web.i18n

import com.cloudbasepredictor.ui.places.PlaceRowTexts
import com.cloudbasepredictor.ui.places.PlacesSheetStrings

/** The chips of the map and the sheets they open: Recent, Launch sites and Favorites. */
data class WebPlacesSheetStrings(
    val recent: String,
    val launchSites: String,
    val sheet: PlacesSheetStrings,
)

internal fun englishPlacesSheetStrings(favorites: String) = WebPlacesSheetStrings(
    recent = "Recent",
    launchSites = "Launch sites",
    sheet = PlacesSheetStrings(
        launchSites = "Launch sites",
        recent = "Recent",
        favorites = favorites,
        nearMapCenter = "Near the map center",
        nearYou = "Near you",
        mapArea = "Map area",
        nearMe = "Near me",
        launchSitesEmpty = "No launch sites near here. Move the map to another area.",
        recentEmpty = "The places whose forecast you open appear here.",
        clear = "Clear",
        addFavorite = "Add %s to favorites",
        isFavorite = "%s is a favorite",
        rows = PlaceRowTexts(
            launchSite = "Launch site",
            point = "Point",
            favorite = "Favorite",
            today = "today, %s",
            yesterday = "yesterday, %s",
            bestDirections = "best %s",
        ),
    ),
)

internal fun germanPlacesSheetStrings(favorites: String) = WebPlacesSheetStrings(
    recent = "Zuletzt",
    launchSites = "Startplätze",
    sheet = PlacesSheetStrings(
        launchSites = "Startplätze",
        recent = "Zuletzt",
        favorites = favorites,
        nearMapCenter = "Nahe der Kartenmitte",
        nearYou = "In deiner Nähe",
        mapArea = "Kartenbereich",
        nearMe = "In meiner Nähe",
        launchSitesEmpty = "Keine Startplätze in der Nähe. Verschiebe die Karte in ein anderes Gebiet.",
        recentEmpty = "Hier erscheinen die Orte, deren Vorhersage du öffnest.",
        clear = "Leeren",
        addFavorite = "%s zu den Favoriten hinzufügen",
        isFavorite = "%s ist ein Favorit",
        rows = PlaceRowTexts(
            launchSite = "Startplatz",
            point = "Punkt",
            favorite = "Favorit",
            today = "heute, %s",
            yesterday = "gestern, %s",
            bestDirections = "am besten %s",
        ),
    ),
)

internal fun spanishPlacesSheetStrings(favorites: String) = WebPlacesSheetStrings(
    recent = "Recientes",
    launchSites = "Sitios de despegue",
    sheet = PlacesSheetStrings(
        launchSites = "Sitios de despegue",
        recent = "Recientes",
        favorites = favorites,
        nearMapCenter = "Cerca del centro del mapa",
        nearYou = "Cerca de ti",
        mapArea = "Zona del mapa",
        nearMe = "Cerca de mí",
        launchSitesEmpty = "No hay sitios de despegue cerca. Mueve el mapa a otra zona.",
        recentEmpty = "Aquí aparecen los lugares cuyo pronóstico abres.",
        clear = "Borrar",
        addFavorite = "Añadir %s a favoritos",
        isFavorite = "%s es un favorito",
        rows = PlaceRowTexts(
            launchSite = "Sitio de despegue",
            point = "Punto",
            favorite = "Favorito",
            today = "hoy, %s",
            yesterday = "ayer, %s",
            bestDirections = "mejor %s",
        ),
    ),
)

internal fun frenchPlacesSheetStrings(favorites: String) = WebPlacesSheetStrings(
    recent = "Récents",
    launchSites = "Sites de décollage",
    sheet = PlacesSheetStrings(
        launchSites = "Sites de décollage",
        recent = "Récents",
        favorites = favorites,
        nearMapCenter = "Près du centre de la carte",
        nearYou = "Près de vous",
        mapArea = "Zone de la carte",
        nearMe = "Près de moi",
        launchSitesEmpty = "Aucun site de décollage à proximité. Déplacez la carte vers une autre zone.",
        recentEmpty = "Les lieux dont vous ouvrez la prévision apparaissent ici.",
        clear = "Effacer",
        addFavorite = "Ajouter %s aux favoris",
        isFavorite = "%s est un favori",
        rows = PlaceRowTexts(
            launchSite = "Site de décollage",
            point = "Point",
            favorite = "Favori",
            today = "aujourd’hui, %s",
            yesterday = "hier, %s",
            bestDirections = "idéal %s",
        ),
    ),
)

internal fun portuguesePlacesSheetStrings(favorites: String) = WebPlacesSheetStrings(
    recent = "Recentes",
    launchSites = "Locais de descolagem",
    sheet = PlacesSheetStrings(
        launchSites = "Locais de descolagem",
        recent = "Recentes",
        favorites = favorites,
        nearMapCenter = "Perto do centro do mapa",
        nearYou = "Perto de si",
        mapArea = "Área do mapa",
        nearMe = "Perto de mim",
        launchSitesEmpty = "Não há locais de descolagem por perto. Mova o mapa para outra zona.",
        recentEmpty = "Aqui aparecem os lugares cuja previsão abre.",
        clear = "Limpar",
        addFavorite = "Adicionar %s aos favoritos",
        isFavorite = "%s é um favorito",
        rows = PlaceRowTexts(
            launchSite = "Local de descolagem",
            point = "Ponto",
            favorite = "Favorito",
            today = "hoje, %s",
            yesterday = "ontem, %s",
            bestDirections = "melhor %s",
        ),
    ),
)

internal fun russianPlacesSheetStrings(favorites: String) = WebPlacesSheetStrings(
    recent = "Недавние",
    launchSites = "Места старта",
    sheet = PlacesSheetStrings(
        launchSites = "Места старта",
        recent = "Недавние",
        favorites = favorites,
        nearMapCenter = "У центра карты",
        nearYou = "Рядом с вами",
        mapArea = "Область карты",
        nearMe = "Рядом со мной",
        launchSitesEmpty = "Рядом нет мест старта. Сдвиньте карту в другой район.",
        recentEmpty = "Здесь появятся места, прогноз которых вы открывали.",
        clear = "Очистить",
        addFavorite = "Добавить %s в избранное",
        isFavorite = "%s в избранном",
        rows = PlaceRowTexts(
            launchSite = "Место старта",
            point = "Точка",
            favorite = "Избранное",
            today = "сегодня, %s",
            yesterday = "вчера, %s",
            bestDirections = "лучше всего %s",
        ),
    ),
)

internal fun georgianPlacesSheetStrings(favorites: String) = WebPlacesSheetStrings(
    recent = "ბოლოს ნანახი",
    launchSites = "ასაფრენი ადგილები",
    sheet = PlacesSheetStrings(
        launchSites = "ასაფრენი ადგილები",
        recent = "ბოლოს ნანახი",
        favorites = favorites,
        nearMapCenter = "რუკის ცენტრთან",
        nearYou = "თქვენთან ახლოს",
        mapArea = "რუკის არე",
        nearMe = "ჩემთან ახლოს",
        launchSitesEmpty = "ახლოს ასაფრენი ადგილები არ არის. გადაიტანეთ რუკა სხვა არეში.",
        recentEmpty = "აქ გამოჩნდება ადგილები, რომელთა პროგნოზსაც გახსნით.",
        clear = "გასუფთავება",
        addFavorite = "%s-ის დამატება რჩეულებში",
        isFavorite = "%s რჩეულებშია",
        rows = PlaceRowTexts(
            launchSite = "ასაფრენი ადგილი",
            point = "წერტილი",
            favorite = "რჩეული",
            today = "დღეს, %s",
            yesterday = "გუშინ, %s",
            bestDirections = "საუკეთესო %s",
        ),
    ),
)

internal fun thaiPlacesSheetStrings(favorites: String) = WebPlacesSheetStrings(
    recent = "ล่าสุด",
    launchSites = "จุดบินขึ้น",
    sheet = PlacesSheetStrings(
        launchSites = "จุดบินขึ้น",
        recent = "ล่าสุด",
        favorites = favorites,
        nearMapCenter = "ใกล้กลางแผนที่",
        nearYou = "ใกล้คุณ",
        mapArea = "พื้นที่แผนที่",
        nearMe = "ใกล้ฉัน",
        launchSitesEmpty = "ไม่มีจุดบินขึ้นใกล้ที่นี่ เลื่อนแผนที่ไปยังพื้นที่อื่น",
        recentEmpty = "สถานที่ที่คุณเปิดดูพยากรณ์จะแสดงที่นี่",
        clear = "ล้าง",
        addFavorite = "เพิ่ม %s ในรายการโปรด",
        isFavorite = "%s อยู่ในรายการโปรด",
        rows = PlaceRowTexts(
            launchSite = "จุดบินขึ้น",
            point = "จุด",
            favorite = "รายการโปรด",
            today = "วันนี้ %s",
            yesterday = "เมื่อวาน %s",
            bestDirections = "ดีที่สุด %s",
        ),
    ),
)

internal fun chinesePlacesSheetStrings(favorites: String) = WebPlacesSheetStrings(
    recent = "最近",
    launchSites = "起飞场",
    sheet = PlacesSheetStrings(
        launchSites = "起飞场",
        recent = "最近",
        favorites = favorites,
        nearMapCenter = "地图中心附近",
        nearYou = "你附近",
        mapArea = "地图区域",
        nearMe = "我附近",
        launchSitesEmpty = "附近没有起飞场。请把地图移到其他区域。",
        recentEmpty = "你打开过预报的地点会显示在这里。",
        clear = "清除",
        addFavorite = "将 %s 加入收藏",
        isFavorite = "%s 已在收藏中",
        rows = PlaceRowTexts(
            launchSite = "起飞场",
            point = "地点",
            favorite = "收藏",
            today = "今天 %s",
            yesterday = "昨天 %s",
            bestDirections = "最佳 %s",
        ),
    ),
)
