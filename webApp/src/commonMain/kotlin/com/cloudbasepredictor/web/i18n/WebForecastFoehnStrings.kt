package com.cloudbasepredictor.web.i18n

import com.cloudbasepredictor.ui.screens.forecast.ForecastFoehnStrings

// Foehn texts, with the same wording as the Android app; English is englishForecastFoehnStrings of the shared code.

val germanForecastFoehnStrings = ForecastFoehnStrings(
    title = "Föhn",
    possible = "möglich",
    likely = "wahrscheinlich",
    strong = "stark",
    noData = "keine Daten",
    openDetails = "Föhn-Details",
    dayMarkPossible = "Föhn möglich",
    dayMarkLikely = "Föhn wahrscheinlich",
    dayMarkStrong = "Starker Föhn",
    dayMarkNoData = "Keine Föhndaten",
    southFoehn = "Südföhn",
    northFoehn = "Nordföhn",
    possibleSouthFoehn = "Südföhn möglich",
    likelySouthFoehn = "Südföhn wahrscheinlich",
    strongSouthFoehn = "Starker Südföhn",
    possibleNorthFoehn = "Nordföhn möglich",
    likelyNorthFoehn = "Nordföhn wahrscheinlich",
    strongNorthFoehn = "Starker Nordföhn",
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
        "wahrscheinlich, voll für stark. Tippe darauf für die Druckkurve der nächsten Tage.",
    helpThermals = "Bei wahrscheinlichem und starkem Föhn ist auch die Thermik schraffiert: Der Föhn kann sie " +
        "zerreißen.",
    helpDays = "Die Balken an einem Tag zeigen seine stärkste Stufe, eins bis drei; ein Fragezeichen heißt, " +
        "dass Werte fehlen.",
    helpRule = "Die App vergleicht den Luftdruck auf Meereshöhe von {south} und {north} aus ICON. Das beschreibt " +
        "die Strömung über die Alpen, nicht ob der Föhn ein bestimmtes Tal erreicht, und keine " +
        "Markierung heißt nicht, dass es sicher ist.",
    twoStepsNote = "Hier kommt „möglich“ allein aus dem Luftdruck. „Wahrscheinlich“ braucht zusätzlich Böen an " +
        "diesem Ort nahe dem Kamm oder, weiter entfernt, keine Kaltluft im Tal; deshalb hat die Kurve dafür kein " +
        "Band.",
    southTyrolNote = "Südlich des Hauptkamms warnt die App vor Nordföhn, deshalb fällt die Kurve unter null. In den " +
        "Tälern nimmt sie Bolzano − Innsbruck, nahe dem Kamm Merano − Landeck, zusammen mit der Böe, der Luftfeuchte " +
        "oder den Temperaturen. Innerhalb von 15 km vom Kamm gibt es von April bis September keine Stufen.",
    launchHeightNote = "Südlich des Hauptkamms oberhalb von etwa 1.550 m kommt die Stufe aus der Böe und einem Wind " +
        "zwischen West und Ost über Nord an diesem Ort, nur für heute und morgen, nicht aus der Kurve; nur „stark“ " +
        "braucht zusätzlich Bolzano − Innsbruck bei −8 hPa oder tiefer. Innerhalb von 15 km vom Kamm gibt es von " +
        "April bis September keine Stufen.",
    heightUnknownNote = "Die Vorhersage nennt für diesen Ort keine Höhe. Deshalb kann die App ein Tal nicht von " +
        "einem Startplatz über etwa 1.550 m unterscheiden und zeigt südlich des Hauptkamms keine Stufen.",
)

val spanishForecastFoehnStrings = ForecastFoehnStrings(
    title = "Foehn",
    possible = "posible",
    likely = "probable",
    strong = "fuerte",
    noData = "sin datos",
    openDetails = "Detalles del foehn",
    dayMarkPossible = "Foehn posible",
    dayMarkLikely = "Foehn probable",
    dayMarkStrong = "Foehn fuerte",
    dayMarkNoData = "Sin datos de foehn",
    southFoehn = "Foehn del sur",
    northFoehn = "Foehn del norte",
    possibleSouthFoehn = "Foehn del sur posible",
    likelySouthFoehn = "Foehn del sur probable",
    strongSouthFoehn = "Foehn del sur fuerte",
    possibleNorthFoehn = "Foehn del norte posible",
    likelyNorthFoehn = "Foehn del norte probable",
    strongNorthFoehn = "Foehn del norte fuerte",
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
        "probable, relleno para fuerte. Tócala para ver la curva de presión de los próximos días.",
    helpThermals = "Con foehn probable y fuerte también se rayan las térmicas: el foehn puede destrozarlas.",
    helpDays = "Las barras de un día muestran su nivel más fuerte, de una a tres; un signo de interrogación " +
        "indica que faltan valores.",
    helpRule = "La app compara la presión a nivel del mar de {south} y {north} según ICON. Describe el flujo " +
        "sobre los Alpes, no si el foehn llega a un valle concreto, y sin marca no significa que sea " +
        "seguro.",
    twoStepsNote = "Aquí «posible» sale solo de la presión. «Probable» necesita además rachas en este lugar cerca de " +
        "la cresta o, más lejos, que no haya aire frío estancado en el valle; por eso la curva no tiene banda para " +
        "él.",
    southTyrolNote = "Al sur de la cresta principal la app avisa de foehn del norte, por eso la curva baja de cero. " +
        "En los valles usa Bolzano − Innsbruck, cerca de la cresta Merano − Landeck, junto con la racha, la humedad " +
        "o las temperaturas. A menos de 15 km de la cresta no hay niveles de abril a septiembre.",
    launchHeightNote = "Al sur de la cresta principal, por encima de unos 1.550 m, el nivel sale de la racha y de un " +
        "viento entre oeste y este pasando por el norte en este lugar, solo para hoy y mañana, no de la curva; solo " +
        "«fuerte» necesita además Bolzano − Innsbruck en −8 hPa o menos. A menos de 15 km de la cresta no hay " +
        "niveles de abril a septiembre.",
    heightUnknownNote = "El pronóstico no da altura para este lugar, así que la app no puede distinguir un valle de " +
        "un despegue por encima de unos 1.550 m y no muestra niveles al sur de la cresta principal.",
)

val frenchForecastFoehnStrings = ForecastFoehnStrings(
    title = "Foehn",
    possible = "possible",
    likely = "probable",
    strong = "fort",
    noData = "pas de données",
    openDetails = "Détails du foehn",
    dayMarkPossible = "Foehn possible",
    dayMarkLikely = "Foehn probable",
    dayMarkStrong = "Foehn fort",
    dayMarkNoData = "Pas de données de foehn",
    southFoehn = "Foehn du sud",
    northFoehn = "Foehn du nord",
    possibleSouthFoehn = "Foehn du sud possible",
    likelySouthFoehn = "Foehn du sud probable",
    strongSouthFoehn = "Fort foehn du sud",
    possibleNorthFoehn = "Foehn du nord possible",
    likelyNorthFoehn = "Foehn du nord probable",
    strongNorthFoehn = "Fort foehn du nord",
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
    helpStrip = "La bande au-dessus de l'axe du temps marque les heures de foehn : points pour possible, " +
        "hachures pour probable, plein pour fort. Touchez-la pour la courbe de pression des prochains " +
        "jours.",
    helpThermals = "Avec un foehn probable ou fort, les thermiques sont hachurés aussi : le foehn peut les déchirer.",
    helpDays = "Les barres d'un jour montrent son niveau le plus fort, de un à trois ; un point d'interrogation " +
        "signifie que des valeurs manquent.",
    helpRule = "L'application compare la pression au niveau de la mer de {south} et {north} selon ICON. Elle " +
        "décrit l'écoulement au-dessus des Alpes, pas si le foehn atteint une vallée donnée, et " +
        "l'absence de marque ne veut pas dire que c'est sûr.",
    twoStepsNote = "Ici, « possible » vient de la seule pression. « Probable » demande aussi des rafales à cet " +
        "endroit près de la crête ou, plus loin, pas d'air froid stagnant dans la vallée ; la courbe n'a donc pas de " +
        "bande pour lui.",
    southTyrolNote = "Au sud de la crête principale, l'application avertit du foehn du nord, la courbe descend donc " +
        "sous zéro. Dans les vallées, elle prend Bolzano − Innsbruck, près de la crête Merano − Landeck, avec la " +
        "rafale, l'humidité ou les températures. À moins de 15 km de la crête, il n'y a pas de niveaux d'avril à " +
        "septembre.",
    launchHeightNote = "Au sud de la crête principale, au-dessus d'environ 1 550 m, le niveau vient de la rafale et " +
        "d'un vent entre ouest et est par le nord à cet endroit, pour aujourd'hui et demain seulement, et non de la " +
        "courbe ; seul « fort » demande aussi Bolzano − Innsbruck à −8 hPa ou moins. À moins de 15 km de la crête, " +
        "il n'y a pas de niveaux d'avril à septembre.",
    heightUnknownNote = "La prévision ne donne pas d'altitude pour cet endroit : l'application ne peut pas " +
        "distinguer une vallée d'un décollage au-dessus d'environ 1 550 m et n'affiche pas de niveaux au sud de la " +
        "crête principale.",
)

val portugueseForecastFoehnStrings = ForecastFoehnStrings(
    title = "Foehn",
    possible = "possível",
    likely = "provável",
    strong = "forte",
    noData = "sem dados",
    openDetails = "Detalhes do foehn",
    dayMarkPossible = "Foehn possível",
    dayMarkLikely = "Foehn provável",
    dayMarkStrong = "Foehn forte",
    dayMarkNoData = "Sem dados de foehn",
    southFoehn = "Foehn do sul",
    northFoehn = "Foehn do norte",
    possibleSouthFoehn = "Foehn do sul possível",
    likelySouthFoehn = "Foehn do sul provável",
    strongSouthFoehn = "Foehn do sul forte",
    possibleNorthFoehn = "Foehn do norte possível",
    likelyNorthFoehn = "Foehn do norte provável",
    strongNorthFoehn = "Foehn do norte forte",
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
        "provável, cheio para forte. Toque nela para ver a curva de pressão dos próximos dias.",
    helpThermals = "Com foehn provável e forte as térmicas também ficam tracejadas: o foehn pode desfazê-las.",
    helpDays = "As barras de um dia mostram o seu nível mais forte, de uma a três; um ponto de interrogação " +
        "indica que faltam valores.",
    helpRule = "A app compara a pressão ao nível do mar de {south} e {north} segundo o ICON. Descreve o " +
        "escoamento sobre os Alpes, não se o foehn chega a um vale concreto, e sem marca não significa " +
        "que seja seguro.",
    twoStepsNote = "Aqui «possível» vem só da pressão. «Provável» precisa também de rajadas neste local perto da " +
        "crista ou, mais longe, de não haver ar frio parado no vale; por isso a curva não tem faixa para ele.",
    southTyrolNote = "A sul da crista principal a app avisa de foehn do norte, por isso a curva desce abaixo de " +
        "zero. Nos vales usa Bolzano − Innsbruck, perto da crista Merano − Landeck, com a rajada, a humidade ou as " +
        "temperaturas. A menos de 15 km da crista não há níveis de abril a setembro.",
    launchHeightNote = "A sul da crista principal, acima de cerca de 1.550 m, o nível vem da rajada e de um vento " +
        "entre oeste e leste passando pelo norte neste local, só para hoje e amanhã, e não da curva; só «forte» " +
        "precisa também de Bolzano − Innsbruck a −8 hPa ou menos. A menos de 15 km da crista não há níveis de abril " +
        "a setembro.",
    heightUnknownNote = "A previsão não dá altitude para este local, por isso a app não consegue distinguir um vale " +
        "de uma descolagem acima de cerca de 1.550 m e não mostra níveis a sul da crista principal.",
)

val russianForecastFoehnStrings = ForecastFoehnStrings(
    title = "Фён",
    possible = "возможен",
    likely = "вероятен",
    strong = "сильный",
    noData = "нет данных",
    openDetails = "Подробно о фёне",
    dayMarkPossible = "Фён возможен",
    dayMarkLikely = "Фён вероятен",
    dayMarkStrong = "Сильный фён",
    dayMarkNoData = "Нет данных о фёне",
    southFoehn = "Южный фён",
    northFoehn = "Северный фён",
    possibleSouthFoehn = "Возможен южный фён",
    likelySouthFoehn = "Вероятен южный фён",
    strongSouthFoehn = "Сильный южный фён",
    possibleNorthFoehn = "Возможен северный фён",
    likelyNorthFoehn = "Вероятен северный фён",
    strongNorthFoehn = "Сильный северный фён",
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
        "сильный. Нажмите на неё, чтобы увидеть кривую давления на ближайшие дни.",
    helpThermals = "При вероятном и сильном фёне термики тоже заштрихованы: фён может их разорвать.",
    helpDays = "Столбики на вкладке дня показывают его самый сильный уровень, от одного до трёх; знак вопроса " +
        "значит, что данных не хватает.",
    helpRule = "Приложение сравнивает давление на уровне моря в {south} и {north} по ICON. Оно описывает поток " +
        "над Альпами, а не то, дойдёт ли фён до конкретной долины, и отсутствие отметки не значит, что " +
        "безопасно.",
    twoStepsNote = "Здесь «возможен» определяется только давлением. Для «вероятен» нужны ещё порывы ветра в этом " +
        "месте у хребта или, дальше от него, отсутствие холодного воздуха в долине, поэтому для него на кривой нет " +
        "полосы.",
    southTyrolNote = "К югу от главного хребта приложение предупреждает о северном фёне, поэтому кривая уходит ниже " +
        "нуля. В долинах оно берёт Больцано − Инсбрук, у хребта Мерано − Ландек, вместе с порывами, влажностью или " +
        "температурами. В пределах 15 км от хребта с апреля по сентябрь уровней нет.",
    launchHeightNote = "К югу от главного хребта выше примерно 1550 м уровень определяется порывами и ветром с " +
        "запада через север на восток в этом месте, только на сегодня и завтра, а не кривой; только для «сильного» " +
        "нужно ещё Больцано − Инсбрук −8 гПа или ниже. В пределах 15 км от хребта с апреля по сентябрь уровней нет.",
    heightUnknownNote = "Прогноз не даёт высоты этого места, поэтому приложение не может отличить долину от старта " +
        "выше примерно 1550 м и не показывает уровни к югу от главного хребта.",
)

val georgianForecastFoehnStrings = ForecastFoehnStrings(
    title = "ფიონი",
    possible = "შესაძლებელია",
    likely = "სავარაუდოა",
    strong = "ძლიერი",
    noData = "მონაცემები არ არის",
    openDetails = "ფიონის დეტალები",
    dayMarkPossible = "ფიონი შესაძლებელია",
    dayMarkLikely = "ფიონი სავარაუდოა",
    dayMarkStrong = "ძლიერი ფიონი",
    dayMarkNoData = "ფიონის მონაცემები არ არის",
    southFoehn = "სამხრეთის ფიონი",
    northFoehn = "ჩრდილოეთის ფიონი",
    possibleSouthFoehn = "შესაძლო სამხრეთის ფიონი",
    likelySouthFoehn = "სავარაუდო სამხრეთის ფიონი",
    strongSouthFoehn = "ძლიერი სამხრეთის ფიონი",
    possibleNorthFoehn = "შესაძლო ჩრდილოეთის ფიონი",
    likelyNorthFoehn = "სავარაუდო ჩრდილოეთის ფიონი",
    strongNorthFoehn = "ძლიერი ჩრდილოეთის ფიონი",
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
    helpStrip = "დროის ღერძის ზემოთ ზოლი აღნიშნავს ფიონის საათებს: წერტილები — შესაძლებელია, დაშტრიხვა — " +
        "სავარაუდოა, სავსე — ძლიერი. შეეხეთ მას მომდევნო დღეების წნევის მრუდისთვის.",
    helpThermals = "სავარაუდო და ძლიერი ფიონის დროს თერმიკებიც დაშტრიხულია: ფიონს შეუძლია მათი დაშლა.",
    helpDays = "დღის ზოლები აჩვენებს მის ყველაზე ძლიერ დონეს, ერთიდან სამამდე; კითხვის ნიშანი ნიშნავს, რომ " +
        "მნიშვნელობები აკლია.",
    helpRule = "აპი ადარებს ზღვის დონის წნევას {south}-სა და {north}-ში ICON-ის მიხედვით. ის აღწერს ნაკადს " +
        "ალპებს ზემოთ და არა იმას, მიაღწევს თუ არა ფიონი კონკრეტულ ხეობას; ნიშნის არარსებობა არ ნიშნავს, " +
        "რომ უსაფრთხოა.",
    twoStepsNote = "აქ „შესაძლებელია“ მხოლოდ წნევიდან გამოდის. „სავარაუდოა“ ასევე მოითხოვს ქარის ბიძგებს ამ ადგილას " +
        "ქედთან ახლოს, ან უფრო შორს — ხეობაში ცივი ჰაერის არარსებობას, ამიტომ მრუდზე მისთვის ზოლი არ არის.",
    southTyrolNote = "მთავარი ქედის სამხრეთით აპი გაფრთხილებთ ჩრდილოეთის ფიონზე, ამიტომ მრუდი ნულს ქვემოთ ეშვება. " +
        "ხეობებში ის იყენებს ბოლცანო − ინსბრუკს, ქედთან ახლოს მერანო − ლანდეკს, ქარის ბიძგთან, ტენიანობასთან ან " +
        "ტემპერატურებთან ერთად. ქედიდან 15 კმ-ის ფარგლებში აპრილიდან სექტემბრამდე დონეები არ არის.",
    launchHeightNote = "მთავარი ქედის სამხრეთით, დაახლოებით 1550 მ-ზე მაღლა, დონე მოდის ამ ადგილას ქარის ბიძგიდან და " +
        "დასავლეთიდან ჩრდილოეთის გავლით აღმოსავლეთამდე ქარიდან, მხოლოდ დღეს და ხვალ, და არა მრუდიდან; მხოლოდ " +
        "„ძლიერს“ სჭირდება ასევე ბოლცანო − ინსბრუკი −8 ჰპა ან ნაკლები. ქედიდან 15 კმ-ის ფარგლებში აპრილიდან " +
        "სექტემბრამდე დონეები არ არის.",
    heightUnknownNote = "პროგნოზი ამ ადგილის სიმაღლეს არ იძლევა, ამიტომ აპი ვერ ასხვავებს ხეობას დაახლოებით 1550 " +
        "მ-ზე მაღლა მდებარე სტარტისგან და მთავარი ქედის სამხრეთით დონეებს არ აჩვენებს.",
)

val thaiForecastFoehnStrings = ForecastFoehnStrings(
    title = "ลมเฟิน",
    possible = "อาจเกิด",
    likely = "น่าจะเกิด",
    strong = "รุนแรง",
    noData = "ไม่มีข้อมูล",
    openDetails = "รายละเอียดลมเฟิน",
    dayMarkPossible = "ลมเฟินอาจเกิด",
    dayMarkLikely = "ลมเฟินน่าจะเกิด",
    dayMarkStrong = "ลมเฟินรุนแรง",
    dayMarkNoData = "ไม่มีข้อมูลลมเฟิน",
    southFoehn = "ลมเฟินจากทิศใต้",
    northFoehn = "ลมเฟินจากทิศเหนือ",
    possibleSouthFoehn = "อาจมีลมเฟินจากทิศใต้",
    likelySouthFoehn = "น่าจะมีลมเฟินจากทิศใต้",
    strongSouthFoehn = "ลมเฟินจากทิศใต้แรง",
    possibleNorthFoehn = "อาจมีลมเฟินจากทิศเหนือ",
    likelyNorthFoehn = "น่าจะมีลมเฟินจากทิศเหนือ",
    strongNorthFoehn = "ลมเฟินจากทิศเหนือแรง",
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
    helpStrip = "แถบเหนือแกนเวลาแสดงชั่วโมงที่มีลมเฟิน: จุดคืออาจเกิด ลายเส้นคือน่าจะเกิด สีทึบคือรุนแรง " +
        "แตะที่แถบเพื่อดูกราฟความกดอากาศของวันถัดไป",
    helpThermals = "เมื่อลมเฟินน่าจะเกิดหรือรุนแรง เทอร์มอลจะมีลายเส้นด้วย เพราะลมเฟินอาจทำให้เทอร์มอลแตกกระจาย",
    helpDays = "แท่งบนวันแสดงระดับที่แรงที่สุดของวันนั้น หนึ่งถึงสามแท่ง เครื่องหมายคำถามหมายถึงข้อมูลขาดหาย",
    helpRule = "แอปเปรียบเทียบความกดอากาศระดับน้ำทะเลของ {south} และ {north} จาก ICON " +
        "ซึ่งอธิบายกระแสลมเหนือเทือกเขาแอลป์ ไม่ได้บอกว่าลมเฟินจะลงถึงหุบเขาใด " +
        "และการไม่มีเครื่องหมายไม่ได้แปลว่าปลอดภัย",
    twoStepsNote = "ที่นี่ “อาจเกิด” มาจากความกดอากาศเพียงอย่างเดียว ส่วน “น่าจะเกิด” " +
        "ต้องมีลมกระโชกที่จุดนี้ใกล้สันเขา หรือถ้าอยู่ไกลออกไปต้องไม่มีอากาศเย็นค้างอยู่ในหุบเขาด้วย " +
        "เส้นกราฟจึงไม่มีแถบสำหรับระดับนี้",
    southTyrolNote = "ทางใต้ของสันเขาหลัก แอปเตือนลมเฟินจากทิศเหนือ เส้นกราฟจึงลดลงต่ำกว่าศูนย์ ในหุบเขาแอปใช้ " +
        "โบลซาโน − อินส์บรุค และใกล้สันเขาใช้ เมราโน − ลันเดค ร่วมกับลมกระโชก ความชื้น หรืออุณหภูมิ ภายในระยะ 15 กม. " +
        "จากสันเขาไม่มีระดับตั้งแต่เดือนเมษายนถึงกันยายน",
    launchHeightNote = "ทางใต้ของสันเขาหลัก ที่สูงกว่าประมาณ 1,550 ม. " +
        "ระดับมาจากลมกระโชกและลมระหว่างทิศตะวันตกถึงตะวันออกผ่านทิศเหนือ ณ ที่นี้ สำหรับวันนี้และพรุ่งนี้เท่านั้น " +
        "ไม่ได้มาจากเส้นกราฟ มีเพียง “รุนแรง” ที่ต้องมี โบลซาโน − อินส์บรุค ที่ −8 hPa หรือต่ำกว่าด้วย ภายในระยะ 15 " +
        "กม. จากสันเขาไม่มีระดับตั้งแต่เดือนเมษายนถึงกันยายน",
    heightUnknownNote = "พยากรณ์ไม่ได้ให้ความสูงของที่นี้ แอปจึงแยกหุบเขาออกจากจุดขึ้นบินที่สูงกว่าประมาณ 1,550 ม. " +
        "ไม่ได้ และไม่แสดงระดับทางใต้ของสันเขาหลัก",
)

val chineseForecastFoehnStrings = ForecastFoehnStrings(
    title = "焚风",
    possible = "可能",
    likely = "较可能",
    strong = "强",
    noData = "无数据",
    openDetails = "焚风详情",
    dayMarkPossible = "可能有焚风",
    dayMarkLikely = "较可能有焚风",
    dayMarkStrong = "强焚风",
    dayMarkNoData = "无焚风数据",
    southFoehn = "南焚风",
    northFoehn = "北焚风",
    possibleSouthFoehn = "可能有南焚风",
    likelySouthFoehn = "很可能有南焚风",
    strongSouthFoehn = "强南焚风",
    possibleNorthFoehn = "可能有北焚风",
    likelyNorthFoehn = "很可能有北焚风",
    strongNorthFoehn = "强北焚风",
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
    helpStrip = "时间轴上方的条带标出焚风时段：圆点表示可能，斜线表示较可能，实心表示强。点按条带可查看未来几天的气压曲线。",
    helpThermals = "焚风较可能或强时，热气流也会画上斜线：焚风可能把热气流吹散。",
    helpDays = "日期上的竖条表示当天最强的等级，一到三条；问号表示缺少数值。",
    helpRule = "应用比较 ICON 给出的 {south} 与 {north} 的海平面气压。它描述越过阿尔卑斯山的气流，而不是焚风是否到达某个山谷；没有标记并不意味着安全。",
    twoStepsNote = "这里的“可能”只看气压。“较可能”还需要：靠近山脊时此处有阵风，离山脊较远时山谷中没有冷空气滞留；因此曲线上没有它的色带。",
    southTyrolNote = "在主山脊以南，应用提示北焚风，因此曲线会降到零以下。在山谷中，它使用博尔扎诺 − 因斯布鲁克，靠近山脊时使用梅拉诺 − 兰德克，并结合阵风、湿度或气温。距山脊 15 公里以内，4 月至 9 " +
        "月不显示等级。",
    launchHeightNote = "在主山脊以南、海拔约 1550 米以上，等级来自此处的阵风和自西经北至东的风，仅限今天和明天，而不是来自曲线；只有“强”还需要博尔扎诺 − 因斯布鲁克达到 −8 hPa 或更低。距山脊 " +
        "15 公里以内，4 月至 9 月不显示等级。",
    heightUnknownNote = "预报没有给出此处的海拔，因此应用无法区分山谷与海拔约 1550 米以上的起飞点，在主山脊以南不显示等级。",
)
