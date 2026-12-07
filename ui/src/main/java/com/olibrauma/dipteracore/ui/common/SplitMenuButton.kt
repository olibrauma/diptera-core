package com.olibrauma.dipteracore.ui.common

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.olibrauma.dipteracore.ui.R

/** One item of [SplitMenuButton]'s menu. */
class MenuAction(
    val label: String,
    val onClick: () -> Unit,
    val enabled: Boolean = true,
)

/**
 * A button combining the main action and a menu of alternatives (Material's split button). The left is the main
 * action ([label], [onClick]); the ▼ on the right is the [actions] menu. ▼ points up only while open. Placed full width
 * with the left part expanding (the rule for a main action alone on a page or sheet).
 *
 * Use it when the options are not equal and most people press the left. If equal, place buttons side by side.
 *
 * @param moreLabel The ▼'s accessibility label ("Other ways to add" and so on).
 * @param icon An icon before the left text.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SplitMenuButton(
    label: String,
    onClick: () -> Unit,
    moreLabel: String,
    actions: List<MenuAction>,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val turn by animateFloatAsState(
        targetValue = if (menuOpen) 180f else 0f,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "splitMenu",
    )
    SplitButtonLayout(
        modifier = modifier.fillMaxWidth(),
        leadingButton = {
            SplitButtonDefaults.LeadingButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
                icon?.let {
                    Icon(painterResource(it), contentDescription = null, modifier = Modifier.size(SmallIconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                }
                Text(label)
            }
        },
        trailingButton = {
            Box {
                SplitButtonDefaults.TrailingButton(
                    checked = menuOpen,
                    onCheckedChange = { menuOpen = it },
                    modifier = Modifier.semantics { contentDescription = moreLabel },
                ) {
                    Icon(
                        painterResource(R.drawable.ic_keyboard_arrow_down),
                        contentDescription = null,
                        modifier = Modifier.size(SmallIconSize).graphicsLayer { rotationZ = turn },
                    )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    actions.forEach { action ->
                        DropdownMenuItem(
                            text = { Text(action.label) },
                            enabled = action.enabled,
                            onClick = {
                                menuOpen = false
                                action.onClick()
                            },
                        )
                    }
                }
            }
        },
    )
}
