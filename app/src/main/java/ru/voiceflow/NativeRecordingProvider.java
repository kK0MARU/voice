package ru.voiceflow;

import android.database.Cursor;
import android.database.MatrixCursor;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsProvider;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.provider.DocumentsContract.Root;
import org.json.JSONObject;
import java.io.File;
import java.io.FileNotFoundException;

/** Read-only SAF root; only a WAV explicitly prepared for delivery is listed. */
public final class NativeRecordingProvider extends DocumentsProvider {
    static final String TITLE="VoiceFlow • запись";
    private static final String ROOT="voiceflow-root";
    private static final String[] ROOT_COLUMNS={Root.COLUMN_ROOT_ID,Root.COLUMN_DOCUMENT_ID,Root.COLUMN_TITLE,Root.COLUMN_SUMMARY,Root.COLUMN_FLAGS,Root.COLUMN_ICON,Root.COLUMN_MIME_TYPES};
    private static final String[] DOC_COLUMNS={Document.COLUMN_DOCUMENT_ID,Document.COLUMN_DISPLAY_NAME,Document.COLUMN_MIME_TYPE,Document.COLUMN_SIZE,Document.COLUMN_LAST_MODIFIED,Document.COLUMN_FLAGS};
    private NativeCaptureStore store;
    @Override public boolean onCreate(){store=new NativeCaptureStore(getContext());return true;}
    @Override public Cursor queryRoots(String[] projection){
        MatrixCursor c=new MatrixCursor(projection==null?ROOT_COLUMNS:projection);
        c.newRow().add(Root.COLUMN_ROOT_ID,ROOT).add(Root.COLUMN_DOCUMENT_ID,ROOT).add(Root.COLUMN_TITLE,TITLE)
          .add(Root.COLUMN_SUMMARY,"Готовая аудиозапись").add(Root.COLUMN_FLAGS,Root.FLAG_LOCAL_ONLY)
          .add(Root.COLUMN_ICON,R.drawable.ic_voice).add(Root.COLUMN_MIME_TYPES,"audio/wav");
        return c;
    }
    @Override public Cursor queryDocument(String doc,String[] projection)throws FileNotFoundException{
        MatrixCursor c=cursor(projection);
        if(ROOT.equals(doc))root(c);else item(c,authorized(doc));
        return c;
    }
    @Override public Cursor queryChildDocuments(String parent,String[] projection,String sort)throws FileNotFoundException{
        if(!ROOT.equals(parent))throw new FileNotFoundException();
        MatrixCursor c=cursor(projection);
        JSONObject j=store.queued();if(j!=null&&!j.optString("export_uri").isEmpty()){
            try{item(c,authorized(j.optString("id")));}catch(FileNotFoundException ignored){}
        }
        c.setNotificationUri(getContext().getContentResolver(),DocumentsContract.buildChildDocumentsUri(getContext().getPackageName()+".recordings",ROOT));
        return c;
    }
    @Override public ParcelFileDescriptor openDocument(String doc,String mode,CancellationSignal signal)throws FileNotFoundException{
        if(!"r".equals(mode))throw new FileNotFoundException("Read only");
        JSONObject j=authorized(doc);
        return ParcelFileDescriptor.open(store.audio(j.optString("id")),ParcelFileDescriptor.MODE_READ_ONLY);
    }
    private JSONObject authorized(String id)throws FileNotFoundException{
        JSONObject j=store.get(id);
        // File is released only after explicit stop/retry. Existing granted read URIs remain usable.
        if(j==null||j.optString("export_uri").isEmpty()||store.audio(id).length()<=44)throw new FileNotFoundException();
        return j;
    }
    private static MatrixCursor cursor(String[] fields){return new MatrixCursor(fields==null?DOC_COLUMNS:fields);}
    private static void root(MatrixCursor c){
        c.newRow().add(Document.COLUMN_DOCUMENT_ID,ROOT).add(Document.COLUMN_DISPLAY_NAME,TITLE)
            .add(Document.COLUMN_MIME_TYPE,Document.MIME_TYPE_DIR).add(Document.COLUMN_FLAGS,0);
    }
    private void item(MatrixCursor c,JSONObject j){
        File f=store.audio(j.optString("id"));
        c.newRow().add(Document.COLUMN_DOCUMENT_ID,j.optString("id")).add(Document.COLUMN_DISPLAY_NAME,j.optString("filename"))
            .add(Document.COLUMN_MIME_TYPE,"audio/wav").add(Document.COLUMN_SIZE,f.length()).add(Document.COLUMN_LAST_MODIFIED,f.lastModified()).add(Document.COLUMN_FLAGS,0);
    }
}
