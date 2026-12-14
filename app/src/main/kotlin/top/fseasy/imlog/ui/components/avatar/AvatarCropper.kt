package top.fseasy.imlog.ui.components.avatar

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.attafitamim.krop.core.crop.AspectRatio
import com.attafitamim.krop.core.crop.CircleCropShape
import com.attafitamim.krop.core.crop.CropResult
import com.attafitamim.krop.core.crop.ImageCropper
import com.attafitamim.krop.core.crop.crop
import com.attafitamim.krop.core.crop.cropperStyle
import com.attafitamim.krop.ui.ImageCropperDialog

/**
 * 封装「系统相册选图 + Krop 圆形裁剪弹窗」的公共宿主。 通过 [launchGalleryPicker] 暴露纯 UI 触发回调，让下游 Content 保持 100% 平台无关。
 *
 * 未来迁移 KMP 时，只需将内部 PickVisualMedia 替换为 FileKit，所有业务 Route/Content 零改动。
 */
@Composable
fun AvatarGalleryCropperHost(
    imageCropper: ImageCropper,
    onCropAvatar: (suspend () -> CropResult) -> Unit,
    content: @Composable (launchGalleryPicker: () -> Unit) -> Unit,
) {
  val appContext = LocalContext.current.applicationContext

  val photoPickerLauncher =
      rememberLauncherForActivityResult(contract = ActivityResultContracts.PickVisualMedia()) { uri
        ->
        if (uri != null) {
          onCropAvatar { imageCropper.crop(uri = uri, context = appContext) }
        }
      }

  val launchGalleryPicker =
      remember(photoPickerLauncher) {
        {
          photoPickerLauncher.launch(
              PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
          )
        }
      }

  content(launchGalleryPicker)

  AvatarCropperDialogHost(imageCropper = imageCropper)
}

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
