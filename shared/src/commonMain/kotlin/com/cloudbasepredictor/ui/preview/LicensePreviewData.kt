package com.cloudbasepredictor.ui.preview

/** The start of a notice from the licence file. */
internal object LicensePreviewData {
    const val LOAD_ERROR = "Could not refresh. Try again later."
    const val RETRY = "Retry"
    val paragraphs = listOf(
        "MapLibre Compose",
        "Copyright (c) 2024, MapLibre Compose contributors\nAll rights reserved.",
        "Redistribution and use in source and binary forms, with or without\n" +
            "modification, are permitted provided that the following conditions are met:",
    )
}
