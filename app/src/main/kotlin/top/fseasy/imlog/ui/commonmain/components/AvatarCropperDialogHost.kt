package top.fseasy.imlog.ui.commonmain.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.attafitamim.krop.core.crop.AspectRatio
import com.attafitamim.krop.core.crop.CircleCropShape
import com.attafitamim.krop.core.crop.ImageCropper
import com.attafitamim.krop.core.crop.cropperStyle
import com.attafitamim.krop.ui.ImageCropperDialog

@Composable
fun AvatarCropperDialogHost(
  imageCropper: ImageCropper,
) {
  val cropState = imageCropper.cropState ?: return

  // 锁定 1:1 比例 + 圆形裁剪框
  val style = remember {
    cropperStyle(
      shapes = listOf(CircleCropShape),
      aspects = listOf(AspectRatio(1, 1)),
    )
  }

  ImageCropperDialog(
    state = cropState,
    style = style,
  )
}