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

    /**
     * Show the download folder: inside the app, in the Tải xuống tab ("Đã tải về máy"). Asking the phone
     * for a file manager only showed unrelated apps on HarmonyOS, whose Android layer has none for folders.
     */
    public static void openFolder(android.app.Activity a) {
        a.startActivity(new Intent(a, OfflineActivity.class)
                .putExtra("folder", true)
                .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
        a.overridePendingTransition(0, 0);
    }
}
