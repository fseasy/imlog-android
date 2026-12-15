package top.fseasy.imlog.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.fseasy.imlog.R

@Composable
fun AppPrimaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    text: String? = null,
    icon: ImageVector? = null,
    content: @Composable (() -> Unit)? = null,
) {
  Button(
      onClick = onClick,
      enabled = enabled && !loading,
      modifier = modifier.defaultMinSize(minWidth = 120.dp, minHeight = 48.dp),
      colors =
          ButtonDefaults.buttonColors(
              containerColor = MaterialTheme.colorScheme.primary,
              contentColor = MaterialTheme.colorScheme.onPrimary,
              disabledContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.38f),
              disabledContentColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.78f),
          ),
      shape = MaterialTheme.shapes.medium,
      elevation =
          ButtonDefaults.buttonElevation(
              defaultElevation = 0.dp,
              pressedElevation = 0.dp,
          ),
  ) {
    when {
      loading -> {
        AppCircularProgress(
            modifier = Modifier,
            size = 20.dp,
            color = MaterialTheme.colorScheme.onPrimary,
            strokeWidth = 2.dp,
        )
      }
      content != null -> content()
      else -> {
        icon?.let {
          Icon(it, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
        }
        text?.let {
          Text(
              text = it,
              fontSize = 15.sp,
              fontWeight = FontWeight.Medium,
          )
        }
      }
    }
  }
}

@Composable
fun AppOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    text: String,
    icon: ImageVector? = null,
) {
  OutlinedButton(
      onClick = onClick,
      enabled = enabled && !loading,
      modifier = modifier.defaultMinSize(minWidth = 120.dp, minHeight = 48.dp),
      colors =
          ButtonDefaults.outlinedButtonColors(
              containerColor = Color.Transparent,
              contentColor = MaterialTheme.colorScheme.onSurface,
              disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
          ),
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      shape = MaterialTheme.shapes.medium,
  ) {
    when {
      loading -> {
        AppCircularProgress(
            modifier = Modifier,
            size = 20.dp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            strokeWidth = 2.dp,
        )
      }
      else -> {
        icon?.let {
          Icon(it, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
        }
        Text(
            text = text,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
        )
      }
    }
  }
}

@Composable
fun AppTextButton(
    onClick: () -> Unit,
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isLoading: Boolean = false,
) {
  TextButton(
      onClick = onClick,
      enabled = enabled && !isLoading,
      modifier = modifier.defaultMinSize(minHeight = 48.dp),
      colors =
          ButtonDefaults.textButtonColors(
              contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
          ),
      shape = MaterialTheme.shapes.medium,
  ) {
    if (isLoading) {
      AppCircularProgress(
          modifier = Modifier,
          size = 18.dp,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          strokeWidth = 2.dp,
      )
    } else {
      Text(
          text = text,
          fontSize = 15.sp,
          fontWeight = FontWeight.Medium,
      )
    }
  }
}

@Composable
fun AppIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector,
    contentDescription: String? = null,
    iconModifier: Modifier = Modifier.size(24.dp),
    tint: Color? = null,
) {
  IconButton(
      onClick = onClick,
      enabled = enabled,
      modifier = modifier,
  ) {
    Icon(
        imageVector = icon,
        contentDescription = contentDescription,
        modifier = iconModifier,
        tint = tint ?: MaterialTheme.colorScheme.onSurface,
    )
  }
}

@Composable
fun AppBackIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
  AppIconButton(
      onClick = onClick,
      modifier = modifier,
      enabled = enabled,
      icon = Icons.AutoMirrored.Filled.ArrowBack,
      contentDescription = stringResource(R.string.btn_back),
  )
}
