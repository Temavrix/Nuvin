package com.temavrix.nuvin

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class Book(
    val id: String,
    val title: String,
    val author: String,
    val description: String? = null,

    @SerialName("cover_url")
    val coverUrl: String? = null,

    @SerialName("file_path")
    val filePath: String,

)
