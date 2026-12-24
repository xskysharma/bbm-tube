fn main() {
    // application icon (resource id 1 is what the window and taskbar use)
    #[cfg(windows)]
    {
        println!("cargo:rerun-if-changed=assets/bbm-tube.rc");
        println!("cargo:rerun-if-changed=assets/bbm-tube.ico");
        let _ = embed_resource::compile("assets/bbm-tube.rc", embed_resource::NONE);
    }
}
