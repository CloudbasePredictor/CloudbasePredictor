package com.cloudbasepredictor.web.i18n

import com.cloudbasepredictor.ui.screens.forecast.ForecastFoehnStrings

// Foehn texts, with the same wording as the Android app; English is englishForecastFoehnStrings of the shared code.

val germanForecastFoehnStrings = ForecastFoehnStrings(
    title = "Föhn",
    possible = "möglich",
    likely = "wahrscheinlich",
    strong = "gefährlich",
    noData = "keine Daten",
    openDetails = "Föhn-Details",
    dayMarkPossible = "Föhn möglich",
    dayMarkLikely = "Föhn wahrscheinlich",
    dayMarkStrong = "Gefährlicher Föhn wahrscheinlich",
    dayMarkNoData = "Keine Föhndaten",
    southFoehn = "Südföhn",
    northFoehn = "Nordföhn",
    possibleSouthFoehn = "Südföhn möglich",
    likelySouthFoehn = "Südföhn wahrscheinlich",
    strongSouthFoehn = "Gefährlicher Südföhn wahrscheinlich",
    possibleNorthFoehn = "Nordföhn möglich",
    likelyNorthFoehn = "Nordföhn wahrscheinlich",
    strongNorthFoehn = "Gefährlicher Nordföhn wahrscheinlich",
    noFoehnData = "Keine Föhndaten",
    downloadFailed = "Der Luftdruck konnte nicht geladen werden. Versuche es später erneut.",
    pressureDifference = "Druck Süd − Nord, hPa",
    sideLabel = "Seite des Hauptkamms",
    sideNorth = "Nord",
    sideSouth = "Süd",
    distanceLabel = "Abstand zum Hauptkamm",
    sourceLabel = "Schätzung aus",
    valleyNote = "Hier weht der Föhn oft über die Berge, ohne das Tal zu erreichen.",
    notSafeNote = "Die Schätzung beschreibt die Strömung über die Alpen, nicht den Wind an einem Startplatz. Keine " +
        "Markierung heißt nicht, dass das Fliegen sicher ist.",
    staleNote = "Ein neuerer Download ist fehlgeschlagen; das sind die zuletzt gespeicherten Werte.",
    helpStrip = "Der Streifen über der Zeitachse markiert die Föhnstunden: Punkte für möglich, Schraffur für " +
        "wahrscheinlich, voll für gefährlichen Föhn. Seine Beschriftung nennt die Stufe des Tages und an wie vielen " +
        "von 10 solchen Tagen Föhn kam. Tippe darauf für die Details und die Druckkurve.",
    helpThermals = "Bei wahrscheinlichem und gefährlichem Föhn ist auch die Thermik schraffiert: Der Föhn kann sie " +
        "zerreißen.",
    helpDays = "Die Marke an einem Tag zeigt seine Stufe zwischen 06 und 18 UTC: ein leerer Punkt für möglich, ein " +
        "voller Punkt für wahrscheinlich, ein Punkt im Ring für gefährlichen Föhn; 6/10 sagt, an wie vielen " +
        "von 10 solchen Tagen Föhn ins Tal kam. Ein Fragezeichen heißt, dass Werte fehlen.",
    helpRule = "Die App vergleicht den Luftdruck auf Meereshöhe von {south} und {north} aus ICON; südlich des Kamms " +
        "prüft sie auch, ob die Luft in {south} trocken ist. Nördlich des Kamms in Tirol senkt ein Kaltluftsee im " +
        "Tal die Stufe. Die Zahlen zählen, an wie vielen von 10 solchen Tagen 2024 bis 2026 Föhn, und gefährlicher " +
        "Föhn mit Böen ab 40 km/h, an den Talstationen der Zone ankam. Der letzte Tag ist unsicherer, und keine " +
        "Markierung heißt nicht, dass es sicher ist.",
    tenths = "{n} von 10",
    valleyLine = "Föhn im Tal: an etwa {n} von 10 solchen Tagen",
    dangerLine = "Gefährlich bei der Landung: an etwa {n} von 10 (Böen ab 40 km/h)",
    dangerHalfLine = "Gefährlich bei der Landung: an etwa der Hälfte solcher Tage (Böen ab 40 km/h)",
    smallPrint = "Gezählt an den Talstationen dieser Zone, 2024 bis 2026. Täler unterscheiden sich stark; das ist " +
        "keine Vorhersage für deinen Landeplatz. In Starthöhe ist der Föhnwind stärker und beginnt früher.",
    helpAloft = "In der Höhe ist der Föhnwind stärker als im Tal: Die Ratgeber raten nördlich des Kamms ab etwa 4 " +
        "hPa vom Fliegen ab.",
)

val spanishForecastFoehnStrings = ForecastFoehnStrings(
    title = "Foehn",
    possible = "posible",
    likely = "probable",
    strong = "peligroso",
    noData = "sin datos",
    openDetails = "Detalles del foehn",
    dayMarkPossible = "Foehn posible",
    dayMarkLikely = "Foehn probable",
    dayMarkStrong = "Foehn peligroso probable",
    dayMarkNoData = "Sin datos de foehn",
    southFoehn = "Foehn del sur",
    northFoehn = "Foehn del norte",
    possibleSouthFoehn = "Foehn del sur posible",
    likelySouthFoehn = "Foehn del sur probable",
    strongSouthFoehn = "Foehn del sur peligroso probable",
    possibleNorthFoehn = "Foehn del norte posible",
    likelyNorthFoehn = "Foehn del norte probable",
    strongNorthFoehn = "Foehn del norte peligroso probable",
    noFoehnData = "Sin datos de foehn",
    downloadFailed = "No se pudo descargar la presión. Inténtalo más tarde.",
    pressureDifference = "Presión sur − norte, hPa",
    sideLabel = "Lado de la cresta principal",
    sideNorth = "norte",
    sideSouth = "sur",
    distanceLabel = "Distancia a la cresta principal",
    sourceLabel = "Estimación con",
    valleyNote = "Aquí el foehn a menudo sopla por encima de las montañas sin llegar al valle.",
    notSafeNote = "La estimación describe el flujo sobre los Alpes, no el viento en un despegue. Sin marca no " +
        "significa que sea seguro volar.",
    staleNote = "Falló una descarga más reciente; estos son los últimos valores guardados.",
    helpStrip = "La franja sobre el eje del tiempo marca las horas de foehn: puntos para posible, rayado para " +
        "probable, relleno para foehn peligroso. Su etiqueta da el nivel del día y en cuántos de 10 días así hubo " +
        "foehn. Tócala para ver los detalles y la curva de presión.",
    helpThermals = "Con foehn probable y peligroso también se rayan las térmicas: el foehn puede destrozarlas.",
    helpDays = "La marca de un día muestra su nivel entre las 06 y las 18 UTC: un punto hueco para posible, un " +
        "punto relleno para probable, un punto en un anillo para foehn peligroso; 6/10 dice en cuántos de " +
        "10 días así llegó el foehn al valle. Un signo de interrogación indica que faltan valores.",
    helpRule = "La app compara la presión a nivel del mar de {south} y {north} según ICON; al sur de la cresta " +
        "también comprueba si el aire en {south} es seco. Al norte de la cresta en el Tirol, un lago de aire frío en " +
        "el valle baja el nivel. Los números cuentan en cuántos de 10 días así el foehn, y el foehn peligroso con " +
        "rachas de 40 km/h o más, llegó a las estaciones de valle de la zona en 2024 a 2026. El último día es menos " +
        "seguro, y sin marca no significa que sea seguro.",
    tenths = "{n} de 10",
    valleyLine = "Foehn en el valle: en unos {n} de 10 días así",
    dangerLine = "Peligroso en el aterrizaje: en unos {n} de 10 (rachas de 40 km/h o más)",
    dangerHalfLine = "Peligroso en el aterrizaje: en cerca de la mitad de los días así (rachas de 40 km/h o más)",
    smallPrint = "Contado en las estaciones de valle de esta zona, 2024 a 2026. Los valles difieren mucho; no es un " +
        "pronóstico para tu aterrizaje. A la altura del despegue el viento de foehn es más fuerte y empieza antes.",
    helpAloft = "En altura el viento de foehn es más fuerte que en el valle: las guías desaconsejan volar al norte " +
        "de la cresta a partir de unos 4 hPa.",
)

val frenchForecastFoehnStrings = ForecastFoehnStrings(
    title = "Foehn",
    possible = "possible",
    likely = "probable",
    strong = "dangereux",
    noData = "pas de données",
    openDetails = "Détails du foehn",
    dayMarkPossible = "Foehn possible",
    dayMarkLikely = "Foehn probable",
    dayMarkStrong = "Foehn dangereux probable",
    dayMarkNoData = "Pas de données de foehn",
    southFoehn = "Foehn du sud",
    northFoehn = "Foehn du nord",
    possibleSouthFoehn = "Foehn du sud possible",
    likelySouthFoehn = "Foehn du sud probable",
    strongSouthFoehn = "Foehn du sud dangereux probable",
    possibleNorthFoehn = "Foehn du nord possible",
    likelyNorthFoehn = "Foehn du nord probable",
    strongNorthFoehn = "Foehn du nord dangereux probable",
    noFoehnData = "Pas de données de foehn",
    downloadFailed = "Impossible de télécharger la pression. Réessayez plus tard.",
    pressureDifference = "Pression sud − nord, hPa",
    sideLabel = "Côté de la crête principale",
    sideNorth = "nord",
    sideSouth = "sud",
    distanceLabel = "Distance à la crête principale",
    sourceLabel = "Estimation d'après",
    valleyNote = "Ici, le foehn souffle souvent au-dessus des montagnes sans atteindre la vallée.",
    notSafeNote = "L'estimation décrit l'écoulement au-dessus des Alpes, pas le vent à un décollage. L'absence de " +
        "marque ne veut pas dire que le vol est sûr.",
    staleNote = "Un téléchargement plus récent a échoué ; ce sont les dernières valeurs enregistrées.",
    helpStrip = "La bande au-dessus de l'axe du temps marque les heures de foehn : points pour possible, hachures " +
        "pour probable, plein pour foehn dangereux. Son libellé donne le niveau du jour et sur combien de 10 jours " +
        "semblables le foehn est venu. Touchez-la pour les détails et la courbe de pression.",
    helpThermals = "Avec un foehn probable ou dangereux, les thermiques sont hachurés aussi : le foehn peut les " +
        "déchirer.",
    helpDays = "La marque d'un jour montre son niveau entre 06 et 18 UTC : un point creux pour possible, un point " +
        "plein pour probable, un point dans un anneau pour foehn dangereux ; 6/10 dit sur combien de 10 " +
        "jours semblables le foehn est descendu dans la vallée. Un point d'interrogation signifie que des " +
        "valeurs manquent.",
    helpRule = "L'application compare la pression au niveau de la mer de {south} et {north} selon ICON ; au sud de " +
        "la crête, elle vérifie aussi si l'air à {south} est sec. Au nord de la crête dans le Tyrol, un lac d'air " +
        "froid dans la vallée abaisse le niveau. Les nombres comptent sur combien de 10 jours semblables le foehn, " +
        "et le foehn dangereux avec des rafales de 40 km/h ou plus, est arrivé aux stations de vallée de la zone de " +
        "2024 à 2026. Le dernier jour est moins sûr, et l'absence de marque ne veut pas dire que c'est sûr.",
    tenths = "{n} sur 10",
    valleyLine = "Foehn dans la vallée : environ {n} jours sur 10 comme celui-ci",
    dangerLine = "Dangereux à l'atterrissage : environ {n} sur 10 (rafales de 40 km/h ou plus)",
    dangerHalfLine = "Dangereux à l'atterrissage : environ la moitié des jours comme celui-ci (rafales de 40 km/h ou " +
        "plus)",
    smallPrint = "Compté aux stations de vallée de cette zone, 2024 à 2026. Les vallées diffèrent beaucoup ; ce " +
        "n'est pas une prévision pour votre atterrissage. À l'altitude du décollage, le vent de foehn est plus fort " +
        "et commence plus tôt.",
    helpAloft = "En altitude, le vent de foehn est plus fort que dans la vallée : les guides déconseillent de voler " +
        "au nord de la crête à partir d'environ 4 hPa.",
)

val portugueseForecastFoehnStrings = ForecastFoehnStrings(
    title = "Foehn",
    possible = "possível",
    likely = "provável",
    strong = "perigoso",
    noData = "sem dados",
    openDetails = "Detalhes do foehn",
    dayMarkPossible = "Foehn possível",
    dayMarkLikely = "Foehn provável",
    dayMarkStrong = "Foehn perigoso provável",
    dayMarkNoData = "Sem dados de foehn",
    southFoehn = "Foehn do sul",
    northFoehn = "Foehn do norte",
    possibleSouthFoehn = "Foehn do sul possível",
    likelySouthFoehn = "Foehn do sul provável",
    strongSouthFoehn = "Foehn do sul perigoso provável",
    possibleNorthFoehn = "Foehn do norte possível",
    likelyNorthFoehn = "Foehn do norte provável",
    strongNorthFoehn = "Foehn do norte perigoso provável",
    noFoehnData = "Sem dados de foehn",
    downloadFailed = "Não foi possível transferir a pressão. Tente mais tarde.",
    pressureDifference = "Pressão sul − norte, hPa",
    sideLabel = "Lado da crista principal",
    sideNorth = "norte",
    sideSouth = "sul",
    distanceLabel = "Distância à crista principal",
    sourceLabel = "Estimativa com",
    valleyNote = "Aqui o foehn sopra muitas vezes por cima das montanhas sem chegar ao vale.",
    notSafeNote = "A estimativa descreve o escoamento sobre os Alpes, não o vento numa descolagem. Sem marca não " +
        "significa que seja seguro voar.",
    staleNote = "Uma transferência mais recente falhou; estes são os últimos valores guardados.",
    helpStrip = "A faixa acima do eixo do tempo marca as horas de foehn: pontos para possível, tracejado para " +
        "provável, cheio para foehn perigoso. A sua etiqueta dá o nível do dia e em quantos de 10 dias assim houve " +
        "foehn. Toque nela para ver os detalhes e a curva de pressão.",
    helpThermals = "Com foehn provável e perigoso as térmicas também ficam tracejadas: o foehn pode desfazê-las.",
    helpDays = "A marca de um dia mostra o seu nível entre as 06 e as 18 UTC: um ponto vazio para possível, um " +
        "ponto cheio para provável, um ponto num anel para foehn perigoso; 6/10 diz em quantos de 10 dias " +
        "assim o foehn chegou ao vale. Um ponto de interrogação indica que faltam valores.",
    helpRule = "A app compara a pressão ao nível do mar de {south} e {north} segundo o ICON; a sul da crista " +
        "verifica também se o ar em {south} está seco. A norte da crista no Tirol, um lago de ar frio no vale baixa " +
        "o nível. Os números contam em quantos de 10 dias assim o foehn, e o foehn perigoso com rajadas de 40 km/h " +
        "ou mais, chegou às estações de vale da zona em 2024 a 2026. O último dia é menos certo, e sem marca não " +
        "significa que seja seguro.",
    tenths = "{n} de 10",
    valleyLine = "Foehn no vale: em cerca de {n} de 10 dias assim",
    dangerLine = "Perigoso na aterragem: em cerca de {n} de 10 (rajadas de 40 km/h ou mais)",
    dangerHalfLine = "Perigoso na aterragem: em cerca de metade dos dias assim (rajadas de 40 km/h ou mais)",
    smallPrint = "Contado nas estações de vale desta zona, 2024 a 2026. Os vales diferem muito; não é uma previsão " +
        "para a tua aterragem. À altura da descolagem o vento de foehn é mais forte e começa mais cedo.",
    helpAloft = "Em altitude o vento de foehn é mais forte do que no vale: os guias desaconselham voar a norte da " +
        "crista a partir de cerca de 4 hPa.",
)

val russianForecastFoehnStrings = ForecastFoehnStrings(
    title = "Фён",
    possible = "возможен",
    likely = "вероятен",
    strong = "опасный",
    noData = "нет данных",
    openDetails = "Подробно о фёне",
    dayMarkPossible = "Фён возможен",
    dayMarkLikely = "Фён вероятен",
    dayMarkStrong = "Вероятен опасный фён",
    dayMarkNoData = "Нет данных о фёне",
    southFoehn = "Южный фён",
    northFoehn = "Северный фён",
    possibleSouthFoehn = "Возможен южный фён",
    likelySouthFoehn = "Вероятен южный фён",
    strongSouthFoehn = "Вероятен опасный южный фён",
    possibleNorthFoehn = "Возможен северный фён",
    likelyNorthFoehn = "Вероятен северный фён",
    strongNorthFoehn = "Вероятен опасный северный фён",
    noFoehnData = "Нет данных о фёне",
    downloadFailed = "Не удалось загрузить давление. Повторите попытку позже.",
    pressureDifference = "Давление юг − север, гПа",
    sideLabel = "Сторона главного хребта",
    sideNorth = "север",
    sideSouth = "юг",
    distanceLabel = "Расстояние до главного хребта",
    sourceLabel = "Оценка по",
    valleyNote = "Здесь фён часто дует над горами, не доходя до долины.",
    notSafeNote = "Оценка описывает поток над Альпами, а не ветер на одном старте. Отсутствие отметки не значит, " +
        "что летать безопасно.",
    staleNote = "Новая загрузка не удалась; это последние сохранённые значения.",
    helpStrip = "Полоса над осью времени отмечает часы фёна: точки — возможен, штриховка — вероятен, сплошная — " +
        "опасный фён. Подпись показывает уровень дня и в скольких из 10 таких дней был фён. Нажмите на неё, чтобы " +
        "увидеть подробности и кривую давления.",
    helpThermals = "При вероятном и опасном фёне термики тоже заштрихованы: фён может их разорвать.",
    helpDays = "Метка на вкладке дня показывает его уровень с 06 до 18 UTC: пустая точка — возможен, закрашенная " +
        "точка — вероятен, точка в кольце — опасный фён; 6/10 — в скольких из 10 таких дней фён доходил до " +
        "долины. Знак вопроса значит, что данных не хватает.",
    helpRule = "Приложение сравнивает давление на уровне моря в {south} и {north} по ICON; к югу от хребта оно также " +
        "проверяет, сухой ли воздух в {south}. К северу от хребта в Тироле застой холодного воздуха в долине " +
        "понижает уровень. Числа показывают, в скольких из 10 таких дней в 2024–2026 годах фён, и опасный фён с " +
        "порывами от 40 км/ч, доходил до долинных станций зоны. Последний день менее надёжен, а отсутствие отметки " +
        "не значит, что безопасно.",
    tenths = "{n} из 10",
    valleyLine = "Фён в долине: примерно в {n} из 10 таких дней",
    dangerLine = "Опасно на посадке: примерно в {n} из 10 (порывы от 40 км/ч)",
    dangerHalfLine = "Опасно на посадке: примерно в половине таких дней (порывы от 40 км/ч)",
    smallPrint = "Подсчитано на долинных станциях этой зоны, 2024–2026. Долины сильно различаются; это не прогноз " +
        "для вашей посадочной площадки. На высоте старта фёновый ветер сильнее и начинается раньше.",
    helpAloft = "Наверху фёновый ветер сильнее, чем в долине: руководства не советуют летать к северу от хребта " +
        "примерно от 4 гПа.",
)

val georgianForecastFoehnStrings = ForecastFoehnStrings(
    title = "ფიონი",
    possible = "შესაძლებელია",
    likely = "სავარაუდოა",
    strong = "საშიში",
    noData = "მონაცემები არ არის",
    openDetails = "ფიონის დეტალები",
    dayMarkPossible = "ფიონი შესაძლებელია",
    dayMarkLikely = "ფიონი სავარაუდოა",
    dayMarkStrong = "საშიში ფიონი სავარაუდოა",
    dayMarkNoData = "ფიონის მონაცემები არ არის",
    southFoehn = "სამხრეთის ფიონი",
    northFoehn = "ჩრდილოეთის ფიონი",
    possibleSouthFoehn = "შესაძლო სამხრეთის ფიონი",
    likelySouthFoehn = "სავარაუდო სამხრეთის ფიონი",
    strongSouthFoehn = "საშიში სამხრეთის ფიონი სავარაუდოა",
    possibleNorthFoehn = "შესაძლო ჩრდილოეთის ფიონი",
    likelyNorthFoehn = "სავარაუდო ჩრდილოეთის ფიონი",
    strongNorthFoehn = "საშიში ჩრდილოეთის ფიონი სავარაუდოა",
    noFoehnData = "ფიონის მონაცემები არ არის",
    downloadFailed = "წნევის ჩამოტვირთვა ვერ მოხერხდა. სცადეთ მოგვიანებით.",
    pressureDifference = "წნევა სამხრეთი − ჩრდილოეთი, ჰპა",
    sideLabel = "მთავარი ქედის მხარე",
    sideNorth = "ჩრდილოეთი",
    sideSouth = "სამხრეთი",
    distanceLabel = "მანძილი მთავარ ქედამდე",
    sourceLabel = "შეფასების წყარო",
    valleyNote = "აქ ფიონი ხშირად მთებს ზემოთ უბერავს და ხეობამდე არ აღწევს.",
    notSafeNote = "შეფასება აღწერს ნაკადს ალპებს ზემოთ და არა ქარს ერთ სასტარტო ადგილზე. ნიშნის არარსებობა არ " +
        "ნიშნავს, რომ ფრენა უსაფრთხოა.",
    staleNote = "ახალი ჩამოტვირთვა ვერ მოხერხდა; ეს ბოლოს შენახული მნიშვნელობებია.",
    helpStrip = "დროის ღერძის ზემოთ ზოლი აღნიშნავს ფიონის საათებს: წერტილები — შესაძლებელია, დაშტრიხვა — სავარაუდოა, " +
        "სავსე — საშიში ფიონი. მისი წარწერა აჩვენებს დღის დონეს და 10 ასეთი დღიდან რამდენში იყო ფიონი. შეეხეთ მას " +
        "დეტალებისა და წნევის მრუდისთვის.",
    helpThermals = "სავარაუდო და საშიში ფიონის დროს თერმიკებიც დაშტრიხულია: ფიონს შეუძლია მათი დაშლა.",
    helpDays = "დღის ნიშანი აჩვენებს მის დონეს 06-დან 18 UTC-მდე: ცარიელი წერტილი — შესაძლებელია, სავსე წერტილი — " +
        "სავარაუდოა, წერტილი რგოლში — საშიში ფიონი; 6/10 აჩვენებს, 10 ასეთი დღიდან რამდენში მიაღწია ფიონმა " +
        "ხეობას. კითხვის ნიშანი ნიშნავს, რომ მნიშვნელობები აკლია.",
    helpRule = "აპი ადარებს ზღვის დონის წნევას {south}-სა და {north}-ში ICON-ის მიხედვით; ქედის სამხრეთით ის ასევე " +
        "ამოწმებს, მშრალია თუ არა ჰაერი {south}-ში. ტიროლში, ქედის ჩრდილოეთით, ხეობაში ჩამდგარი ცივი ჰაერი ამცირებს " +
        "დონეს. რიცხვები აჩვენებს, 10 ასეთი დღიდან რამდენში მიაღწია 2024–2026 წლებში ზონის ხეობის სადგურებს ფიონმა " +
        "და საშიშმა ფიონმა 40 კმ/სთ ან მეტი ბიძგებით. ბოლო დღე ნაკლებად სანდოა, ნიშნის არარსებობა კი არ ნიშნავს, რომ " +
        "უსაფრთხოა.",
    tenths = "{n} 10-დან",
    valleyLine = "ფიონი ხეობაში: ასეთი დღეების დაახლოებით {n} 10-დან",
    dangerLine = "საშიშია დაშვებისას: დაახლოებით {n} 10-დან (ბიძგები 40 კმ/სთ ან მეტი)",
    dangerHalfLine = "საშიშია დაშვებისას: ასეთი დღეების დაახლოებით ნახევარში (ბიძგები 40 კმ/სთ ან მეტი)",
    smallPrint = "დათვლილია ამ ზონის ხეობის სადგურებზე, 2024–2026. ხეობები ძალიან განსხვავდება; ეს არ არის პროგნოზი " +
        "თქვენი დასაშვები მოედნისთვის. სტარტის სიმაღლეზე ფიონის ქარი უფრო ძლიერია და ადრე იწყება.",
    helpAloft = "სიმაღლეზე ფიონის ქარი ხეობაზე ძლიერია: სახელმძღვანელოები ქედის ჩრდილოეთით დაახლოებით 4 ჰპა-დან " +
        "ფრენას არ გირჩევენ.",
)

val thaiForecastFoehnStrings = ForecastFoehnStrings(
    title = "ลมเฟิน",
    possible = "อาจเกิด",
    likely = "น่าจะเกิด",
    strong = "อันตราย",
    noData = "ไม่มีข้อมูล",
    openDetails = "รายละเอียดลมเฟิน",
    dayMarkPossible = "ลมเฟินอาจเกิด",
    dayMarkLikely = "ลมเฟินน่าจะเกิด",
    dayMarkStrong = "น่าจะมีลมเฟินอันตราย",
    dayMarkNoData = "ไม่มีข้อมูลลมเฟิน",
    southFoehn = "ลมเฟินจากทิศใต้",
    northFoehn = "ลมเฟินจากทิศเหนือ",
    possibleSouthFoehn = "อาจมีลมเฟินจากทิศใต้",
    likelySouthFoehn = "น่าจะมีลมเฟินจากทิศใต้",
    strongSouthFoehn = "น่าจะมีลมเฟินจากทิศใต้ที่อันตราย",
    possibleNorthFoehn = "อาจมีลมเฟินจากทิศเหนือ",
    likelyNorthFoehn = "น่าจะมีลมเฟินจากทิศเหนือ",
    strongNorthFoehn = "น่าจะมีลมเฟินจากทิศเหนือที่อันตราย",
    noFoehnData = "ไม่มีข้อมูลลมเฟิน",
    downloadFailed = "ดาวน์โหลดความกดอากาศไม่สำเร็จ ลองอีกครั้งภายหลัง",
    pressureDifference = "ความกดอากาศ ใต้ − เหนือ, hPa",
    sideLabel = "ฝั่งของสันเขาหลัก",
    sideNorth = "เหนือ",
    sideSouth = "ใต้",
    distanceLabel = "ระยะห่างจากสันเขาหลัก",
    sourceLabel = "ประมาณจาก",
    valleyNote = "ที่นี่ลมเฟินมักพัดข้ามภูเขาไปโดยไม่ลงถึงหุบเขา",
    notSafeNote = "การประมาณนี้อธิบายกระแสลมเหนือเทือกเขาแอลป์ ไม่ใช่ลมที่จุดบินขึ้นแห่งใดแห่งหนึ่ง " +
        "การไม่มีเครื่องหมายไม่ได้แปลว่าบินได้อย่างปลอดภัย",
    staleNote = "การดาวน์โหลดครั้งใหม่ล้มเหลว นี่คือค่าที่บันทึกไว้ล่าสุด",
    helpStrip = "แถบเหนือแกนเวลาแสดงชั่วโมงที่มีลมเฟิน: จุดคืออาจเกิด ลายเส้นคือน่าจะเกิด สีทึบคือลมเฟินอันตราย " +
        "ป้ายของแถบบอกระดับของวันและจำนวนวันจาก 10 วันแบบนี้ที่มีลมเฟิน แตะที่แถบเพื่อดูรายละเอียดและกราฟความกดอากาศ",
    helpThermals = "เมื่อลมเฟินน่าจะเกิดหรืออันตราย เทอร์มอลจะมีลายเส้นด้วย เพราะลมเฟินอาจทำให้เทอร์มอลแตกกระจาย",
    helpDays = "เครื่องหมายบนวันแสดงระดับของวันนั้นระหว่าง 06 ถึง 18 UTC: จุดกลวงคืออาจเกิด จุดทึบคือน่าจะเกิด " +
        "จุดในวงแหวนคือลมเฟินอันตราย และ 6/10 บอกว่าใน 10 วันแบบนี้มีลมเฟินลงถึงหุบเขากี่วัน " +
        "เครื่องหมายคำถามหมายถึงข้อมูลขาดหาย",
    helpRule = "แอปเปรียบเทียบความกดอากาศระดับน้ำทะเลของ {south} และ {north} จาก ICON " +
        "และทางใต้ของสันเขายังตรวจว่าอากาศที่ {south} แห้งหรือไม่ ทางเหนือของสันเขาในทีโรล " +
        "แอ่งอากาศเย็นในหุบเขาจะลดระดับลง ตัวเลขนับว่าใน 10 วันแบบนี้ ช่วงปี 2024 ถึง 2026 มีลมเฟิน " +
        "และลมเฟินอันตรายที่มีลมกระโชก 40 กม./ชม. ขึ้นไป มาถึงสถานีในหุบเขาของโซนนี้กี่วัน วันสุดท้ายแน่นอนน้อยกว่า " +
        "และการไม่มีเครื่องหมายไม่ได้แปลว่าปลอดภัย",
    tenths = "{n} ใน 10",
    valleyLine = "ลมเฟินในหุบเขา: ประมาณ {n} ใน 10 วันแบบนี้",
    dangerLine = "อันตรายตอนลงจอด: ประมาณ {n} ใน 10 (ลมกระโชก 40 กม./ชม. ขึ้นไป)",
    dangerHalfLine = "อันตรายตอนลงจอด: ประมาณครึ่งหนึ่งของวันแบบนี้ (ลมกระโชก 40 กม./ชม. ขึ้นไป)",
    smallPrint = "นับจากสถานีในหุบเขาของโซนนี้ ปี 2024 ถึง 2026 หุบเขาแต่ละแห่งต่างกันมาก " +
        "นี่ไม่ใช่พยากรณ์สำหรับจุดลงจอดของคุณ ที่ความสูงจุดขึ้นบิน ลมเฟินแรงกว่าและเริ่มเร็วกว่า",
    helpAloft = "ที่ระดับสูง ลมเฟินแรงกว่าในหุบเขา คู่มือแนะนำไม่ให้บินทางเหนือของสันเขาเมื่อความต่างความกดประมาณ 4 " +
        "hPa ขึ้นไป",
)

val chineseForecastFoehnStrings = ForecastFoehnStrings(
    title = "焚风",
    possible = "可能",
    likely = "较可能",
    strong = "危险",
    noData = "无数据",
    openDetails = "焚风详情",
    dayMarkPossible = "可能有焚风",
    dayMarkLikely = "较可能有焚风",
    dayMarkStrong = "较可能有危险焚风",
    dayMarkNoData = "无焚风数据",
    southFoehn = "南焚风",
    northFoehn = "北焚风",
    possibleSouthFoehn = "可能有南焚风",
    likelySouthFoehn = "很可能有南焚风",
    strongSouthFoehn = "较可能有危险南焚风",
    possibleNorthFoehn = "可能有北焚风",
    likelyNorthFoehn = "很可能有北焚风",
    strongNorthFoehn = "较可能有危险北焚风",
    noFoehnData = "无焚风数据",
    downloadFailed = "无法下载气压，请稍后重试。",
    pressureDifference = "气压 南 − 北，hPa",
    sideLabel = "位于主山脊的",
    sideNorth = "北侧",
    sideSouth = "南侧",
    distanceLabel = "距主山脊",
    sourceLabel = "估算依据",
    valleyNote = "这里的焚风常常从山上吹过，而不下到山谷。",
    notSafeNote = "该估算描述的是越过阿尔卑斯山的气流，而不是某个起飞场的风。没有标记并不意味着可以安全飞行。",
    staleNote = "较新的下载失败；这些是最后保存的数值。",
    helpStrip = "时间轴上方的条带标出焚风时段：圆点表示可能，斜线表示较可能，实心表示危险焚风。条带的标签给出当天的等级，以及 10 个类似日子中有几天出现焚风。点按条带可查看详情和气压曲线。",
    helpThermals = "焚风较可能或危险时，热气流也会画上斜线：焚风可能把热气流吹散。",
    helpDays = "日期上的标记表示当天 06 至 18 UTC 之间的等级：空心圆点表示可能，实心圆点表示较可能，带圆环的圆点表示危险焚风；6/10 表示 10 个类似日子中有几天焚风下到山谷。问号表示缺少数值。",
    helpRule = "应用比较 ICON 给出的 {south} 与 {north} 的海平面气压；在山脊以南还会检查 {south} 的空气是否干燥。在蒂罗尔的山脊以北，谷中的冷空气湖会降低等级。数字统计 2024 至 " +
        "2026 年间，10 个类似日子中有几天焚风以及阵风达 40 公里/小时以上的危险焚风到达本区的山谷站。最后一天的把握较低；没有标记并不意味着安全。",
    tenths = "10 天中 {n} 天",
    valleyLine = "山谷中的焚风：类似日子中约 10 天有 {n} 天",
    dangerLine = "降落时危险：约 10 天有 {n} 天（阵风 40 公里/小时以上）",
    dangerHalfLine = "降落时危险：类似日子中约有一半（阵风 40 公里/小时以上）",
    smallPrint = "按本区山谷站统计，2024 至 2026 年。各山谷差别很大；这不是你着陆场的预报。在起飞高度，焚风更强，开始得也更早。",
    helpAloft = "高空的焚风比山谷里更强：指南建议在山脊以北气压差约 4 hPa 起不要飞行。",
)
