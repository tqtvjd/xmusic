package com.xmusic.feature.mine

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.model.FavoriteCategory
import com.xmusic.core.model.Track

/**
 * 生成以歌手名为基础的默认分组名建议（如「周杰伦的歌」）。
 */
internal fun defaultArtistCategoryBaseName(track: Track): String {
    val artist = track.artist.trim()
    return if (artist.isNotEmpty()) "${artist}的歌" else "新建分组"
}

/**
 * 为待创建分组名消重：若已存在同名分组，按「名称（2）」「名称（3）」依次自增后缀。
 */
internal fun resolveUniqueFavoriteCategoryName(
    rawName: String,
    existingNames: Collection<String>
): String {
    val base = rawName.trim().ifEmpty { "新建分组" }
    val existing = existingNames.map { it.trim().lowercase() }.toSet()
    if (base.lowercase() !in existing) return base
    var suffix = 2
    while ("$base（$suffix）".lowercase() in existing) {
        suffix++
    }
    return "$base（$suffix）"
}

/**
 * 计算收藏分组多选弹窗的初始选中集合：
 * - 歌曲已在任意分组中收藏时，回显其全部所属分组；
 * - 歌曲尚未收藏时，默认预选「默认收藏」（若无则选首个分组）。
 */
internal fun initialFavoriteCategorySelection(
    track: Track,
    categories: List<FavoriteCategory>
): Set<String> {
    val existing = categories
        .filter { cat -> cat.tracks.any { it.platform == track.platform && it.id == track.id } }
        .map { it.id }
        .toSet()
    if (existing.isNotEmpty()) return existing
    val fallback = categories.firstOrNull { it.isDefault }?.id ?: categories.firstOrNull()?.id
    return setOfNotNull(fallback)
}

/** 切换多选集合中某个分组的勾选状态。 */
internal fun toggleFavoriteCategorySelection(
    current: Set<String>,
    categoryId: String
): Set<String> = if (categoryId in current) current - categoryId else current + categoryId

/**
 * 收藏分组多选居中弹窗（对齐 H5 原型 fav-picker-dialog）：
 * - 打开时已收藏回显其全部所属分组，未收藏默认预选「默认收藏」；
 * - 支持多选勾选与取消勾选（取消勾选可从对应分组移除，全部取消可移除全部收藏）；
 * - 支持直接点击「+ 新建」以「XXX的歌」快捷新建（重名自动追加「（2）」递增后缀）并自动追加勾选。
 */
@Composable
fun FavoriteCategoryPickerSheet(
    track: Track,
    categories: List<FavoriteCategory>,
    onCreateCategory: (String) -> FavoriteCategory?,
    onApplyCategories: (Set<String>) -> Unit,
    onDismiss: () -> Unit
) {
    val validCategoryIds = remember(categories) {
        categories.mapTo(HashSet()) { it.id }
    }
    val existingIds = remember(track.id, track.platform, categories) {
        categories
            .filter { cat -> cat.tracks.any { it.platform == track.platform && it.id == track.id } }
            .map { it.id }
            .toSet()
    }
    val initialSelectedIds = remember(track.id, track.platform, categories) {
        initialFavoriteCategorySelection(track, categories)
    }
    var selectedIds by remember(track.id, track.platform) { mutableStateOf(initialSelectedIds) }
    val validSelectedIds = remember(selectedIds, validCategoryIds) {
        selectedIds.intersect(validCategoryIds)
    }
    var newCategoryName by remember { mutableStateOf("") }
    var inputFocused by remember { mutableStateOf(false) }
    val defaultPlaceholder = remember(track.artist) { defaultArtistCategoryBaseName(track) }
    fun submitNewCategory() {
        val rawBase = newCategoryName.trim().ifEmpty { defaultPlaceholder }
        val uniqueName = resolveUniqueFavoriteCategoryName(
            rawName = rawBase,
            existingNames = categories.map { it.name }
        )
        val created = onCreateCategory(uniqueName)
        if (created != null) {
            selectedIds = validSelectedIds + created.id
            newCategoryName = ""
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 18.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "收藏到分组",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = XMusicIcons.Close,
                            contentDescription = "关闭",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // 歌曲信息淡主色高亮胶囊
                val pillBg = lerp(
                    MaterialTheme.colorScheme.surfaceContainer,
                    MaterialTheme.colorScheme.primaryContainer,
                    0.55f
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(pillBg)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = track.name,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Text(
                        text = "·",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                    )
                    Text(
                        text = track.artist,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "支持多选分组，取消勾选可从对应分组移除",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(10.dp))

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 224.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    items(categories, key = { it.id }) { category ->
                        val checked = category.id in validSelectedIds
                        val rowShape = RoundedCornerShape(12.dp)
                        val checkShape = RoundedCornerShape(5.dp)
                        val rowBg = if (checked) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainer
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(rowShape)
                                .background(rowBg)
                                .then(
                                    if (checked) {
                                        Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, rowShape)
                                    } else {
                                        Modifier
                                    }
                                )
                                .clickable(role = Role.Checkbox) {
                                    selectedIds = toggleFavoriteCategorySelection(validSelectedIds, category.id)
                                }
                                .semantics { this.selected = checked }
                                .padding(horizontal = 12.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(18.dp)
                                    .clip(checkShape)
                                    .background(
                                        if (checked) MaterialTheme.colorScheme.primary else Color.Transparent
                                    )
                                    .border(
                                        width = 1.6.dp,
                                        color = if (checked) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                                        },
                                        shape = checkShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (checked) {
                                    Icon(
                                        imageVector = XMusicIcons.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = category.name,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (checked) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "${category.tracks.size}首",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Normal,
                                color = if (checked) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // 快捷新建分组行（无分隔线；空输入直接点击「+ 新建」自动使用「XXX的歌」并重名自增）
                val inputShape = RoundedCornerShape(12.dp)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 40.dp)
                            .clip(inputShape)
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .then(
                                if (inputFocused) {
                                    Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, inputShape)
                                } else {
                                    Modifier
                                }
                            )
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (newCategoryName.isEmpty()) {
                            Text(
                                text = defaultPlaceholder,
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.52f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = newCategoryName,
                            onValueChange = { newCategoryName = it },
                            singleLine = true,
                            textStyle = TextStyle(
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { submitNewCategory() }),
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { inputFocused = it.isFocused }
                        )
                    }

                    Box(
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .clickable(role = Role.Button, onClick = ::submitNewCategory)
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "+ 新建",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                val isClearingAll = existingIds.isNotEmpty() && validSelectedIds.isEmpty()
                val confirmEnabled = isClearingAll || validSelectedIds.isNotEmpty()
                val confirmLabel = when {
                    isClearingAll -> "移除收藏"
                    validSelectedIds.isNotEmpty() -> "确定 (${validSelectedIds.size})"
                    else -> "确定"
                }
                val confirmBg = when {
                    !confirmEnabled -> MaterialTheme.colorScheme.primary.copy(alpha = 0.38f)
                    isClearingAll -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.primary
                }
                val confirmFg = if (isClearingAll) {
                    MaterialTheme.colorScheme.onError
                } else {
                    MaterialTheme.colorScheme.onPrimary
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .heightIn(min = 38.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .clickable(role = Role.Button, onClick = onDismiss)
                            .padding(horizontal = 18.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "取消",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    Box(
                        modifier = Modifier
                            .heightIn(min = 38.dp)
                            .clip(CircleShape)
                            .background(confirmBg)
                            .clickable(enabled = confirmEnabled, role = Role.Button) {
                                onApplyCategories(validSelectedIds)
                                onDismiss()
                            }
                            .padding(horizontal = 20.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = confirmLabel,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = confirmFg,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}
