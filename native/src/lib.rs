use jni::{
    objects::{JClass, JString},
    sys::{jint, jstring},
    JNIEnv,
};
use std::path::Path;

#[no_mangle]
pub extern "system" fn Java_com_sususgh_browser_download_NativeDownload_downloadHttpNative(
    mut env: JNIEnv,
    _class: JClass,
    url: JString,
    destination: JString,
    connections: jint,
) -> jstring {
    let result = (|| -> Result<String, String> {
        let url: String = env.get_string(&url).map_err(|error| error.to_string())?.into();
        let destination: String = env.get_string(&destination).map_err(|error| error.to_string())?.into();
        if !(url.starts_with("https://") || url.starts_with("http://")) {
            return Err("Only HTTP and HTTPS downloads are supported".to_owned());
        }
        susu_download_core::http::download_http(
            &url,
            Path::new(&destination),
            connections.clamp(1, 128) as usize,
        ).map_err(|error| format!("{error:?}"))?;
        Ok("OK".to_owned())
    })();

    let message = result.unwrap_or_else(|error| error);
    env.new_string(message).map(|value| value.into_raw()).unwrap_or(std::ptr::null_mut())
}
