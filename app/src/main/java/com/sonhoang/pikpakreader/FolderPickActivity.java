package com.sonhoang.pikpakreader;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

/** Invisible screen that shows Android's folder picker and remembers the folder for downloads. */
public class FolderPickActivity extends AppCompatActivity {

    private final ActivityResultLauncher<Uri> pick = registerForActivityResult(
            new ActivityResultContracts.OpenDocumentTree(), uri -> {
                if (uri != null) {
                    try {
                        getContentResolver().takePersistableUriPermission(uri,
                                Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                        // drop the permission of a previously chosen folder
                        String old = Prefs.downloadTree(this);
                        if (!old.isEmpty() && !old.equals(uri.toString())) {
                            try {
                                getContentResolver().releasePersistableUriPermission(Uri.parse(old),
                                        Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                            } catch (Exception ignored) { }
                        }
                        Prefs.setDownloadTree(this, uri.toString());
                        Toast.makeText(this, "File tải về sẽ lưu vào: " + DownloadService.folderName(this),
                                Toast.LENGTH_LONG).show();
                    } catch (Exception e) {
                        Toast.makeText(this, "Không dùng được thư mục này: " + App.errorText(e), Toast.LENGTH_LONG).show();
                    }
                }
                finish();
                overridePendingTransition(0, 0);
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState == null) {
            String cur = Prefs.downloadTree(this);
            Uri start = null;
            if (!cur.isEmpty()) {
                Uri t = Uri.parse(cur);
                start = DocumentsContract.buildDocumentUriUsingTree(t, DocumentsContract.getTreeDocumentId(t));
            }
            try {
                pick.launch(start);
            } catch (Exception e) {
                Toast.makeText(this, "Máy không có trình chọn thư mục", Toast.LENGTH_LONG).show();
                finish();
            }
        }
    }

    /** Show the download folder in a file manager. */
    public static void openFolder(android.app.Activity a) {
        String tree = Prefs.downloadTree(a);
        Uri dir;
        if (!tree.isEmpty()) {
            Uri t = Uri.parse(tree);
            dir = DocumentsContract.buildDocumentUriUsingTree(t, DocumentsContract.getTreeDocumentId(t));
        } else {
            dir = DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Download/PikPak");
        }
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(dir, DocumentsContract.Document.MIME_TYPE_DIR);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            a.startActivity(i);
            return;
        } catch (Exception ignored) { }
        try {   // fall back: open the phone's file manager
            Intent f = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_FILES);
            f.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            a.startActivity(f);
            Toast.makeText(a, "Thư mục: " + DownloadService.folderName(a), Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(a, "Mở trình quản lý file rồi vào: " + DownloadService.folderName(a), Toast.LENGTH_LONG).show();
        }
    }
}
