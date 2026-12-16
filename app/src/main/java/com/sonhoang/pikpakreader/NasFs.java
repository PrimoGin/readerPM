package com.sonhoang.pikpakreader;

import com.hierynomus.msdtyp.AccessMask;
import com.hierynomus.msfscc.FileAttributes;
import com.hierynomus.msfscc.fileinformation.FileIdBothDirectoryInformation;
import com.hierynomus.mssmb2.SMB2CreateDisposition;
import com.hierynomus.mssmb2.SMB2ShareAccess;
import com.hierynomus.smbj.SMBClient;
import com.hierynomus.smbj.SmbConfig;
import com.hierynomus.smbj.auth.AuthenticationContext;
import com.hierynomus.smbj.connection.Connection;
import com.hierynomus.smbj.session.Session;
import com.hierynomus.smbj.share.DiskShare;
import com.hierynomus.smbj.share.Share;

import org.apache.commons.net.ftp.FTP;
import org.apache.commons.net.ftp.FTPClient;
import org.apache.commons.net.ftp.FTPFile;
import org.apache.commons.net.ftp.FTPReply;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import okhttp3.Credentials;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/** Listing and reading files on a NAS over SMB, FTP or WebDAV. Paths are "/"-separated, relative to the share/root. */
public final class NasFs {

    private NasFs() { }

    public static class Item {
        public String name, path;
        public boolean dir;
        public long size;
    }

    // ------------------------------------------------------------------ public api

    public static List<Item> list(Nas n, String path) throws IOException {
        try {
            switch (n.type) {
                case Nas.FTP: return ftpList(n, path);
                case Nas.DAV: return davList(n, path);
                default: return smbList(n, path);
            }
        } catch (IOException e) {
            n.resetRoute();
            forget(n.id);
            throw e;
        } catch (RuntimeException e) {
            n.resetRoute();
            forget(n.id);
            throw new IOException(e.getMessage() == null ? e.toString() : e.getMessage(), e);
        }
    }

    /** Bytes from {@code offset} on; the caller closes the stream. */
    public static InputStream open(Nas n, String path, long offset) throws IOException {
        try {
            switch (n.type) {
                case Nas.FTP: return ftpOpen(n, path, offset);
                case Nas.DAV: return davOpen(n, path, offset);
                default: return smbOpen(n, path, offset);
            }
        } catch (RuntimeException e) {
            forget(n.id);
            throw new IOException(e.getMessage() == null ? e.toString() : e.getMessage(), e);
        }
    }

    /** Size in bytes, or -1. */
    public static long size(Nas n, String path) throws IOException {
        String parent = parent(path), name = nameOf(path);
        for (Item it : list(n, parent)) if (it.name.equals(name)) return it.size;
        return -1;
    }

    /** {total, free} bytes of the NAS share (SMB only; the others do not report it). */
    public static long[] space(Nas n) throws IOException {
        if (!Nas.SMB.equals(n.type)) return null;
        com.hierynomus.smbj.share.DiskShare s = share(n);
        com.hierynomus.smbj.share.ShareInfo i = s.getShareInformation();
        return new long[]{i.getTotalSpace(), i.getFreeSpace()};
    }

    public static boolean exists(Nas n, String path) {
        try { return size(n, path) >= 0; } catch (Exception e) { return false; }
    }

    static String parent(String p) {
        String s = trim(p);
        int i = s.lastIndexOf('/');
        return i <= 0 ? "" : s.substring(0, i);
    }

    static String nameOf(String p) {
        String s = trim(p);
        int i = s.lastIndexOf('/');
        return i < 0 ? s : s.substring(i + 1);
    }

    static String trim(String p) {
        String s = p == null ? "" : p.replace('\\', '/');
        while (s.startsWith("/")) s = s.substring(1);
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        return s;
    }

    static String join(String a, String b) {
        String x = trim(a), y = trim(b);
        return x.isEmpty() ? y : y.isEmpty() ? x : x + "/" + y;
    }

    // ------------------------------------------------------------------ SMB (smbj)

    private static final Map<String, Object[]> SMB = new HashMap<>();   // nas id -> {client, connection, session, share}

    static synchronized void forget(String id) {
        Object[] o = SMB.remove(id);
        if (o != null) {
            try { ((Share) o[3]).close(); } catch (Exception ignored) { }
            try { ((Session) o[2]).close(); } catch (Exception ignored) { }
            try { ((Connection) o[1]).close(); } catch (Exception ignored) { }
            try { ((SMBClient) o[0]).close(); } catch (Exception ignored) { }
        }
    }

    private static synchronized DiskShare share(Nas n) throws IOException {
        Object[] o = SMB.get(n.id);
        if (o != null) {
            DiskShare s = (DiskShare) o[3];
            if (s.isConnected()) return s;
            forget(n.id);
        }
        String shareName = trim(n.path);
        if (shareName.isEmpty()) throw new IOException("Chưa nhập tên thư mục chia sẻ (share) của NAS");
        String sub = "";
        int slash = shareName.indexOf('/');
        if (slash > 0) { sub = shareName.substring(slash + 1); shareName = shareName.substring(0, slash); }
        SmbConfig cfg = SmbConfig.builder()
                .withSecurityProvider(new com.hierynomus.security.bc.BCSecurityProvider())
                .withTimeout(30, TimeUnit.SECONDS)
                .withSoTimeout(45, TimeUnit.SECONDS)
                .build();
        SMBClient client = new SMBClient(cfg);
        Connection con = client.connect(n.host(), n.port());
        AuthenticationContext auth = n.user.isEmpty()
                ? AuthenticationContext.guest()
                : new AuthenticationContext(n.user, n.pass.toCharArray(), "");
        Session session = con.authenticate(auth);
        Share share = session.connectShare(shareName);
        if (!(share instanceof DiskShare)) throw new IOException("\"" + shareName + "\" không phải thư mục chia sẻ");
        SMB.put(n.id, new Object[]{client, con, session, share, sub});
        return (DiskShare) share;
    }

    private static synchronized String smbBase(Nas n) {
        Object[] o = SMB.get(n.id);
        return o == null ? "" : (String) o[4];
    }

    private static String smbPath(Nas n, String path) {
        return join(smbBase(n), path).replace('/', '\\');
    }

    private static List<Item> smbList(Nas n, String path) throws IOException {
        DiskShare s = share(n);
        List<Item> out = new ArrayList<>();
        for (FileIdBothDirectoryInformation f : s.list(smbPath(n, path))) {
            String name = f.getFileName();
            if (name.equals(".") || name.equals("..") || name.startsWith(".")) continue;
            Item it = new Item();
            it.name = name;
            it.path = join(path, name);
            it.dir = (f.getFileAttributes() & FileAttributes.FILE_ATTRIBUTE_DIRECTORY.getValue()) != 0;
            it.size = it.dir ? 0 : f.getEndOfFile();
            out.add(it);
        }
        return out;
    }

    private static InputStream smbOpen(Nas n, String path, long offset) throws IOException {
        DiskShare s = share(n);
        com.hierynomus.smbj.share.File f = s.openFile(smbPath(n, path), EnumSet.of(AccessMask.GENERIC_READ), null,
                EnumSet.of(SMB2ShareAccess.FILE_SHARE_READ, SMB2ShareAccess.FILE_SHARE_WRITE),
                SMB2CreateDisposition.FILE_OPEN, null);
        return new InputStream() {
            long pos = offset;
            final byte[] one = new byte[1];

            @Override public int read() throws IOException {
                int r = read(one, 0, 1);
                return r <= 0 ? -1 : one[0] & 0xff;
            }

            @Override public int read(byte[] b, int off, int len) throws IOException {
                try {
                    int r = f.read(b, pos, off, Math.min(len, 1 << 20));
                    if (r <= 0) return -1;
                    pos += r;
                    return r;
                } catch (RuntimeException e) {
                    throw new IOException(e);
                }
            }

            @Override public void close() {
                try { f.close(); } catch (Exception ignored) { }
            }
        };
    }

    // ------------------------------------------------------------------ FTP (commons-net)

    private static FTPClient ftp(Nas n) throws IOException {
        FTPClient c = new FTPClient();
        c.setControlEncoding("UTF-8");
        c.setConnectTimeout(15000);
        c.setDefaultTimeout(30000);
        c.connect(n.host(), n.port());
        if (!FTPReply.isPositiveCompletion(c.getReplyCode())) {
            c.disconnect();
            throw new IOException("Máy chủ FTP từ chối kết nối");
        }
        if (!c.login(n.user.isEmpty() ? "anonymous" : n.user, n.user.isEmpty() ? "" : n.pass)) {
            c.disconnect();
            throw new IOException("Sai tên đăng nhập hoặc mật khẩu FTP");
        }
        c.enterLocalPassiveMode();
        c.setFileType(FTP.BINARY_FILE_TYPE);
        c.setSoTimeout(30000);
        return c;
    }

    private static String ftpPath(Nas n, String path) {
        return "/" + join(n.path, path);
    }

    private static List<Item> ftpList(Nas n, String path) throws IOException {
        FTPClient c = ftp(n);
        try {
            List<Item> out = new ArrayList<>();
            for (FTPFile f : c.listFiles(ftpPath(n, path))) {
                if (f == null) continue;
                String name = f.getName();
                if (name.equals(".") || name.equals("..") || name.startsWith(".")) continue;
                Item it = new Item();
                it.name = name;
                it.path = join(path, name);
                it.dir = f.isDirectory();
                it.size = it.dir ? 0 : f.getSize();
                out.add(it);
            }
            return out;
        } finally {
            try { c.logout(); } catch (Exception ignored) { }
            try { c.disconnect(); } catch (Exception ignored) { }
        }
    }

    private static InputStream ftpOpen(Nas n, String path, long offset) throws IOException {
        FTPClient c = ftp(n);
        if (offset > 0) c.setRestartOffset(offset);
        InputStream in = c.retrieveFileStream(ftpPath(n, path));
        if (in == null) {
            c.disconnect();
            throw new IOException("Không mở được file trên FTP");
        }
        return new FilterInputStream(in) {
            @Override public void close() throws IOException {
                try { super.close(); } catch (Exception ignored) { }
                try { c.abort(); } catch (Exception ignored) { }
                try { c.disconnect(); } catch (Exception ignored) { }
            }
        };
    }

    // ------------------------------------------------------------------ WebDAV (OkHttp)

    private static final OkHttpClient HTTP = new OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .build();

    static String davUrl(Nas n, String path) throws IOException {
        String base = (n.https ? "https://" : "http://") + n.host() + ":" + n.port();
        StringBuilder sb = new StringBuilder(base);
        for (String part : join(n.path, path).split("/")) {
            if (part.isEmpty()) continue;
            sb.append('/').append(android.net.Uri.encode(part));
        }
        return sb.toString();
    }

    private static Request.Builder davReq(Nas n, String url) {
        Request.Builder b = new Request.Builder().url(url);
        if (!n.user.isEmpty()) b.header("Authorization", Credentials.basic(n.user, n.pass));
        return b;
    }

    private static List<Item> davList(Nas n, String path) throws IOException {
        String url = davUrl(n, path) + "/";
        RequestBody body = RequestBody.create("<?xml version=\"1.0\"?><d:propfind xmlns:d=\"DAV:\"><d:prop>"
                + "<d:resourcetype/><d:getcontentlength/></d:prop></d:propfind>", MediaType.get("application/xml"));
        try (Response r = HTTP.newCall(davReq(n, url).method("PROPFIND", body).header("Depth", "1").build()).execute()) {
            if (r.code() == 401) throw new IOException("Sai tên đăng nhập hoặc mật khẩu WebDAV");
            if (!r.isSuccessful()) throw new IOException("WebDAV trả lỗi " + r.code());
            String xml = r.body() == null ? "" : r.body().string();
            return davParse(xml, path, android.net.Uri.parse(url).getPath());
        }
    }

    private static List<Item> davParse(String xml, String path, String selfPath) throws IOException {
        List<Item> out = new ArrayList<>();
        try {
            org.xmlpull.v1.XmlPullParser p = android.util.Xml.newPullParser();
            p.setFeature(org.xmlpull.v1.XmlPullParser.FEATURE_PROCESS_NAMESPACES, true);
            p.setInput(new java.io.StringReader(xml));
            String href = null, tag;
            boolean dir = false;
            long size = 0;
            int ev = p.getEventType();
            while (ev != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                if (ev == org.xmlpull.v1.XmlPullParser.START_TAG) {
                    tag = p.getName();
                    if ("response".equals(tag)) { href = null; dir = false; size = 0; }
                    else if ("href".equals(tag)) href = p.nextText();
                    else if ("collection".equals(tag)) dir = true;
                    else if ("getcontentlength".equals(tag)) {
                        try { size = Long.parseLong(p.nextText().trim()); } catch (Exception ignored) { }
                    }
                } else if (ev == org.xmlpull.v1.XmlPullParser.END_TAG && "response".equals(p.getName()) && href != null) {
                    String hp = android.net.Uri.parse(href).getPath();
                    if (hp == null) hp = href;
                    if (!trim(hp).equals(trim(selfPath))) {
                        String name = android.net.Uri.decode(nameOf(hp));
                        if (!name.isEmpty() && !name.startsWith(".")) {
                            Item it = new Item();
                            it.name = name;
                            it.path = join(path, name);
                            it.dir = dir;
                            it.size = size;
                            out.add(it);
                        }
                    }
                }
                ev = p.next();
            }
        } catch (Exception e) {
            throw new IOException("Không đọc được danh sách WebDAV: " + e.getMessage());
        }
        return out;
    }

    private static InputStream davOpen(Nas n, String path, long offset) throws IOException {
        Request.Builder b = davReq(n, davUrl(n, path));
        if (offset > 0) b.header("Range", "bytes=" + offset + "-");
        Response r = HTTP.newCall(b.build()).execute();
        if (!r.isSuccessful() || r.body() == null) {
            r.close();
            throw new IOException("WebDAV trả lỗi " + r.code());
        }
        InputStream in = r.body().byteStream();
        if (offset > 0 && r.code() == 200) {          // server ignored Range: skip ourselves
            long left = offset;
            while (left > 0) {
                long k = in.skip(left);
                if (k <= 0) break;
                left -= k;
            }
        }
        return in;
    }
}
