package com.example.ui.screens

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import com.example.ui.components.CompactExternalLinkButton

internal fun wowheadRecipeSearchUrl(name: String): String =
    "https://www.wowhead.com/classic/search?q=${Uri.encode(name)}"

@Composable
internal fun RecipeLearningLink(
    name: String,
    modifier: Modifier = Modifier
) {
    val links = LocalUriHandler.current
    CompactExternalLinkButton(
        contentDescription = "Where to learn $name on Wowhead",
        onClick = { runCatching { links.openUri(wowheadRecipeSearchUrl(name)) } },
        modifier = modifier.testTag("recipe_wowhead_link_${name.lowercase().replace(Regex("[^a-z0-9]+"), "_")}")
    )
}
