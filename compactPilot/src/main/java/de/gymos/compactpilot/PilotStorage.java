package de.gymos.compactpilot;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/** Atomic verified model import; private app sandbox only. No path supplied by a caller. */
final class PilotStorage {
    static File directory(File root) throws IOException {
        File dir = new File(root, "compact-pilot-v1");
        if (!dir.getCanonicalFile().getParentFile().equals(root.getCanonicalFile()) || Files.isSymbolicLink(dir.toPath())) throw new IOException("invalid directory");
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("directory unavailable");
        return dir;
    }
    static void cleanOrphans(File root) throws IOException {
        File dir=directory(root); File[] files=dir.listFiles(); if(files==null)throw new IOException("directory unavailable");
        for (File file:files) if(file.getName().startsWith("import-") && file.getName().endsWith(".part") && !Files.isSymbolicLink(file.toPath()) && file.isFile() && !file.delete()) throw new IOException("cleanup failed");
    }
    static File model(File root) throws IOException {
        File dir=directory(root), file=new File(dir,PilotSpec.FILE);
        if (!file.getCanonicalFile().getParentFile().equals(dir.getCanonicalFile()) || Files.isSymbolicLink(file.toPath())) throw new IOException("invalid model path");
        return file;
    }
    static boolean verify(InputStream input, OutputStream output, long expected, String hash, AtomicBoolean cancelled) throws Exception {
        if (expected <= 0 || !hash.matches("[0-9a-f]{64}")) return false;
        MessageDigest sha=MessageDigest.getInstance("SHA-256");
        byte[] buffer=new byte[128*1024]; long length=0;
        for (int n; (n=input.read(buffer)) != -1;) {
            if (cancelled.get()) return false;
            if (n == 0) continue;
            length+=n; if (length>expected) return false;
            sha.update(buffer,0,n); if(output!=null) output.write(buffer,0,n);
        }
        if(cancelled.get() || length!=expected) return false;
        StringBuilder hex=new StringBuilder();
        for(byte b:sha.digest())hex.append(String.format(Locale.ROOT,"%02x",b&255));
        return hash.contentEquals(hex);
    }
    static boolean importModel(File root,InputStream input,AtomicBoolean cancelled) throws Exception {
        File dir=directory(root), target=model(root);
        if(dir.getUsableSpace()<PilotSpec.BYTES+(128L<<20)) return false;
        File tmp=File.createTempFile("import-", ".part", dir);
        try {
            try(FileOutputStream output=new FileOutputStream(tmp)) {
                if(!verify(input,output,PilotSpec.BYTES,PilotSpec.SHA256,cancelled))return false;
                output.getFD().sync();
            }
            if(cancelled.get()) return false;
            Files.move(tmp.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            return true;
        } finally { if(tmp.exists())tmp.delete(); }
    }
}
