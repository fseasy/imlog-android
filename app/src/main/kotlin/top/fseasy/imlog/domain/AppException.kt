package top.fseasy.imlog.domain

class DbUnexpectedResultException(tableSource: String, message: String) :
    RuntimeException("Db Table $tableSource SQL result get unexpected: $message")

class DbDeserializationException(message: String, cause: Throwable? = null) :
    RuntimeException(message, cause)

class PathResolveException(
    message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)

class FileIoException(
    message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)

/**
 * 存储层统一异常基类（KMP commonMain 兼容）。
 *
 * 业务层通用兜底只需捕获 [StorageException]； 若需要精细处理特定故障（如 SAF 授权失效后引导用户重新选目录），可按子类精确匹配。
 */
sealed class StorageException(
    message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause) {

  /** SAF 根目录未配置、已被移除或 Direct URI 非法（常见恢复手段：引导用户重新选择目录） */
  class RootUnavailable(
      message: String,
      cause: Throwable? = null,
  ) : StorageException(message, cause)

  /** 权限被系统拒绝（如 SAF 持久化权限被收回、SecurityException） */
  class PermissionDenied(
      message: String,
      cause: Throwable? = null,
  ) : StorageException(message, cause)

  /** 目标文件或目录不存在 */
  class NotFound(
      message: String,
      cause: Throwable? = null,
  ) : StorageException(message, cause)

  /** 路径格式非法或节点类型冲突（如期望是目录但同路径已存在普通文件） */
  class InvalidPath(
      message: String,
      cause: Throwable? = null,
  ) : StorageException(message, cause)

  /** 底层流读写或未知存储 I/O 失败（如磁盘空间不足、Provider 异常） */
  class IoFailed(
      message: String,
      cause: Throwable? = null,
  ) : StorageException(message, cause)
}
