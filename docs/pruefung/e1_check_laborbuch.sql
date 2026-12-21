-- ORD_Studio · Laborbuch · 21.12.2026 20:58 · 16 Aufrufe
-- Jeder Block arbeitet auf einer Kopie des Objekts und endet mit ROLLBACK.

-- 20:57:59 · B01 · analysieren(p_quelle IN ORDSource, p_optionen IN VARCHAR2) → VARCHAR2
-- ORD_Studio · ORDX-Labor · ORDX ordx.ordx_format.analysieren · B01
-- läuft auf einer Kopie des Objekts; danach ROLLBACK
SET SERVEROUTPUT ON SIZE UNLIMITED
DECLARE
  o_med   ORDSYS.ORDImage;
  l_tmp   BLOB;
  l_tmpc  CLOB;
  l_t0    TIMESTAMP WITH TIME ZONE;
  l_dt    INTERVAL DAY(3) TO SECOND(6);
  l_code  NUMBER;
  l_text  VARCHAR2(32767);
  l_ms    NUMBER;
  l_vor   VARCHAR2(32767);
  l_nach  VARCHAR2(32767);
  l_aus   CLOB;
  l_blob  BLOB;
  l_clob  CLOB;
  v_p_quelle ORDSYS.ORDSOURCE;
  v_p_optionen VARCHAR2(32767);
  v_r     VARCHAR2(32767);
  FUNCTION a_lob(l BLOB) RETURN VARCHAR2 IS
  BEGIN
    IF l IS NULL THEN RETURN 'NULL'; END IF;
    RETURN DBMS_LOB.GETLENGTH(l) || ' Byte';
  END;
  FUNCTION a_clob(l CLOB) RETURN VARCHAR2 IS
  BEGIN
    IF l IS NULL THEN RETURN 'NULL'; END IF;
    RETURN DBMS_LOB.GETLENGTH(l) || ' Zeichen';
  END;
  FUNCTION a_bfile(f BFILE) RETURN VARCHAR2 IS
    l_d VARCHAR2(128);
    l_n VARCHAR2(4000);
  BEGIN
    IF f IS NULL THEN RETURN NULL; END IF;
    DBMS_LOB.FILEGETNAME(f, l_d, l_n);
    RETURN l_d || '/' || l_n;
  END;
  FUNCTION a_q(q ORDSYS.ORDSource) RETURN VARCHAR2 IS
  BEGIN
    IF q IS NULL THEN RETURN 'source=NULL'; END IF;
    RETURN 'source.srcType=' || q.srcType || CHR(10) || 'source.srcLocation=' || q.srcLocation
        || CHR(10) || 'source.srcName=' || q.srcName || CHR(10) || 'source.local=' || q.local
        || CHR(10) || 'source.updateTime=' || TO_CHAR(q.updateTime, 'YYYY-MM-DD HH24:MI:SS')
        || CHR(10) || 'source.localData=' || a_lob(q.localData);
  END;
  FUNCTION a_img(o ORDSYS.ORDImage) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'height=' || o.height || CHR(10) || 'width=' || o.width || CHR(10) || 'contentLength='
        || o.contentLength || CHR(10) || 'fileFormat=' || o.fileFormat || CHR(10) || 'contentFormat='
        || o.contentFormat || CHR(10) || 'compressionFormat=' || o.compressionFormat || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_aud(o ORDSYS.ORDAudio) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'description=' || o.description || CHR(10) || 'format=' || o.format || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || 'encoding=' || o.encoding || CHR(10)
        || 'numberOfChannels=' || o.numberOfChannels || CHR(10) || 'samplingRate=' || o.samplingRate
        || CHR(10) || 'sampleSize=' || o.sampleSize || CHR(10) || 'compressionType='
        || o.compressionType || CHR(10) || 'audioDuration=' || o.audioDuration || CHR(10)
        || 'comments=' || a_clob(o.comments) || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_vid(o ORDSYS.ORDVideo) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'description=' || o.description || CHR(10) || 'format=' || o.format || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || 'width=' || o.width || CHR(10) || 'height='
        || o.height || CHR(10) || 'frameResolution=' || o.frameResolution || CHR(10) || 'frameRate='
        || o.frameRate || CHR(10) || 'videoDuration=' || o.videoDuration || CHR(10)
        || 'numberOfFrames=' || o.numberOfFrames || CHR(10) || 'compressionType=' || o.compressionType
        || CHR(10) || 'numberOfColors=' || o.numberOfColors || CHR(10) || 'bitRate=' || o.bitRate
        || CHR(10) || 'comments=' || a_clob(o.comments) || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_doc(o ORDSYS.ORDDoc) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'format=' || o.format || CHR(10) || 'mimeType=' || o.mimeType || CHR(10)
        || 'contentLength=' || o.contentLength || CHR(10) || 'comments=' || a_clob(o.comments)
        || CHR(10) || a_q(o.source);
  END;
  PROCEDURE aus(n VARCHAR2, t VARCHAR2, w VARCHAR2) IS
  BEGIN
    DBMS_OUTPUT.PUT_LINE(n || ' (' || t || '): ' || NVL(w, 'NULL'));
  END;
BEGIN
  SELECT t.bild INTO o_med FROM ka_bild t WHERE t.medium_id = 1000;
  -- die Kopie: Inhalt und comments in temporaere LOBs, die Tabelle bleibt unberuehrt
  IF o_med.source IS NOT NULL AND o_med.source.localData IS NOT NULL THEN
    DBMS_LOB.CREATETEMPORARY(l_tmp, TRUE);
    IF DBMS_LOB.GETLENGTH(o_med.source.localData) > 0 THEN
      DBMS_LOB.COPY(l_tmp, o_med.source.localData, DBMS_LOB.GETLENGTH(o_med.source.localData));
    END IF;
    o_med.source.localData := l_tmp;
  END IF;
  v_p_quelle := o_med.source;
  v_p_optionen := 'tiefe=struktur';
  l_vor := a_q(v_p_quelle);
  l_t0 := SYSTIMESTAMP;
  BEGIN
    v_r := ordx.ordx_format.analysieren(p_quelle => v_p_quelle, p_optionen => v_p_optionen);
  EXCEPTION
    WHEN OTHERS THEN
      l_code := SQLCODE;
      l_text := SQLERRM || CHR(10) || DBMS_UTILITY.FORMAT_ERROR_BACKTRACE;
  END;
  l_dt := SYSTIMESTAMP - l_t0;
  l_ms := EXTRACT(DAY FROM l_dt) * 86400000 + EXTRACT(HOUR FROM l_dt) * 3600000
          + EXTRACT(MINUTE FROM l_dt) * 60000 + EXTRACT(SECOND FROM l_dt) * 1000;
  l_nach := a_q(v_p_quelle);
  aus('RETURN', 'VARCHAR2', v_r);
  BEGIN IF DBMS_LOB.ISTEMPORARY(l_tmp) = 1 THEN DBMS_LOB.FREETEMPORARY(l_tmp); END IF; EXCEPTION WHEN OTHERS THEN NULL; END;
  BEGIN IF DBMS_LOB.ISTEMPORARY(l_tmpc) = 1 THEN DBMS_LOB.FREETEMPORARY(l_tmpc); END IF; EXCEPTION WHEN OTHERS THEN NULL; END;
  DBMS_OUTPUT.PUT_LINE('Dauer: ' || ROUND(l_ms, 1) || ' ms');
  IF l_code IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('wirft ' || l_text); END IF;
  IF l_vor IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('vorher:' || CHR(10) || l_vor); END IF;
  IF l_nach IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('nachher:' || CHR(10) || l_nach); END IF;
END;
/
ROLLBACK;

-- 20:57:59 · B01 · set_properties(p_bild IN OUT ORDImage)
-- ORD_Studio · ORDX-Labor · ORDSYS ORDSYS.ORDImage.setProperties · B01
-- läuft auf einer Kopie des Objekts; danach ROLLBACK
SET SERVEROUTPUT ON SIZE UNLIMITED
DECLARE
  o_med   ORDSYS.ORDImage;
  l_tmp   BLOB;
  l_tmpc  CLOB;
  l_t0    TIMESTAMP WITH TIME ZONE;
  l_dt    INTERVAL DAY(3) TO SECOND(6);
  l_code  NUMBER;
  l_text  VARCHAR2(32767);
  l_ms    NUMBER;
  l_vor   VARCHAR2(32767);
  l_nach  VARCHAR2(32767);
  l_aus   CLOB;
  l_blob  BLOB;
  l_clob  CLOB;
  v_self  ORDSYS.ORDIMAGE;
  FUNCTION a_lob(l BLOB) RETURN VARCHAR2 IS
  BEGIN
    IF l IS NULL THEN RETURN 'NULL'; END IF;
    RETURN DBMS_LOB.GETLENGTH(l) || ' Byte';
  END;
  FUNCTION a_clob(l CLOB) RETURN VARCHAR2 IS
  BEGIN
    IF l IS NULL THEN RETURN 'NULL'; END IF;
    RETURN DBMS_LOB.GETLENGTH(l) || ' Zeichen';
  END;
  FUNCTION a_bfile(f BFILE) RETURN VARCHAR2 IS
    l_d VARCHAR2(128);
    l_n VARCHAR2(4000);
  BEGIN
    IF f IS NULL THEN RETURN NULL; END IF;
    DBMS_LOB.FILEGETNAME(f, l_d, l_n);
    RETURN l_d || '/' || l_n;
  END;
  FUNCTION a_q(q ORDSYS.ORDSource) RETURN VARCHAR2 IS
  BEGIN
    IF q IS NULL THEN RETURN 'source=NULL'; END IF;
    RETURN 'source.srcType=' || q.srcType || CHR(10) || 'source.srcLocation=' || q.srcLocation
        || CHR(10) || 'source.srcName=' || q.srcName || CHR(10) || 'source.local=' || q.local
        || CHR(10) || 'source.updateTime=' || TO_CHAR(q.updateTime, 'YYYY-MM-DD HH24:MI:SS')
        || CHR(10) || 'source.localData=' || a_lob(q.localData);
  END;
  FUNCTION a_img(o ORDSYS.ORDImage) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'height=' || o.height || CHR(10) || 'width=' || o.width || CHR(10) || 'contentLength='
        || o.contentLength || CHR(10) || 'fileFormat=' || o.fileFormat || CHR(10) || 'contentFormat='
        || o.contentFormat || CHR(10) || 'compressionFormat=' || o.compressionFormat || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_aud(o ORDSYS.ORDAudio) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'description=' || o.description || CHR(10) || 'format=' || o.format || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || 'encoding=' || o.encoding || CHR(10)
        || 'numberOfChannels=' || o.numberOfChannels || CHR(10) || 'samplingRate=' || o.samplingRate
        || CHR(10) || 'sampleSize=' || o.sampleSize || CHR(10) || 'compressionType='
        || o.compressionType || CHR(10) || 'audioDuration=' || o.audioDuration || CHR(10)
        || 'comments=' || a_clob(o.comments) || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_vid(o ORDSYS.ORDVideo) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'description=' || o.description || CHR(10) || 'format=' || o.format || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || 'width=' || o.width || CHR(10) || 'height='
        || o.height || CHR(10) || 'frameResolution=' || o.frameResolution || CHR(10) || 'frameRate='
        || o.frameRate || CHR(10) || 'videoDuration=' || o.videoDuration || CHR(10)
        || 'numberOfFrames=' || o.numberOfFrames || CHR(10) || 'compressionType=' || o.compressionType
        || CHR(10) || 'numberOfColors=' || o.numberOfColors || CHR(10) || 'bitRate=' || o.bitRate
        || CHR(10) || 'comments=' || a_clob(o.comments) || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_doc(o ORDSYS.ORDDoc) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'format=' || o.format || CHR(10) || 'mimeType=' || o.mimeType || CHR(10)
        || 'contentLength=' || o.contentLength || CHR(10) || 'comments=' || a_clob(o.comments)
        || CHR(10) || a_q(o.source);
  END;
  PROCEDURE aus(n VARCHAR2, t VARCHAR2, w VARCHAR2) IS
  BEGIN
    DBMS_OUTPUT.PUT_LINE(n || ' (' || t || '): ' || NVL(w, 'NULL'));
  END;
BEGIN
  SELECT t.bild INTO o_med FROM ka_bild t WHERE t.medium_id = 1000;
  -- die Kopie: Inhalt und comments in temporaere LOBs, die Tabelle bleibt unberuehrt
  IF o_med.source IS NOT NULL AND o_med.source.localData IS NOT NULL THEN
    DBMS_LOB.CREATETEMPORARY(l_tmp, TRUE);
    IF DBMS_LOB.GETLENGTH(o_med.source.localData) > 0 THEN
      DBMS_LOB.COPY(l_tmp, o_med.source.localData, DBMS_LOB.GETLENGTH(o_med.source.localData));
    END IF;
    o_med.source.localData := l_tmp;
  END IF;
  v_self := o_med;
  l_vor := a_img(v_self);
  l_t0 := SYSTIMESTAMP;
  BEGIN
    v_self.setProperties();
  EXCEPTION
    WHEN OTHERS THEN
      l_code := SQLCODE;
      l_text := SQLERRM || CHR(10) || DBMS_UTILITY.FORMAT_ERROR_BACKTRACE;
  END;
  l_dt := SYSTIMESTAMP - l_t0;
  l_ms := EXTRACT(DAY FROM l_dt) * 86400000 + EXTRACT(HOUR FROM l_dt) * 3600000
          + EXTRACT(MINUTE FROM l_dt) * 60000 + EXTRACT(SECOND FROM l_dt) * 1000;
  l_nach := a_img(v_self);
  BEGIN IF DBMS_LOB.ISTEMPORARY(l_tmp) = 1 THEN DBMS_LOB.FREETEMPORARY(l_tmp); END IF; EXCEPTION WHEN OTHERS THEN NULL; END;
  BEGIN IF DBMS_LOB.ISTEMPORARY(l_tmpc) = 1 THEN DBMS_LOB.FREETEMPORARY(l_tmpc); END IF; EXCEPTION WHEN OTHERS THEN NULL; END;
  DBMS_OUTPUT.PUT_LINE('Dauer: ' || ROUND(l_ms, 1) || ' ms');
  IF l_code IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('wirft ' || l_text); END IF;
  IF l_vor IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('vorher:' || CHR(10) || l_vor); END IF;
  IF l_nach IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('nachher:' || CHR(10) || l_nach); END IF;
END;
/
ROLLBACK;

-- ORD_Studio · ORDX-Labor · ORDX ordx.ordx_image.set_properties · B01
-- läuft auf einer Kopie des Objekts; danach ROLLBACK
SET SERVEROUTPUT ON SIZE UNLIMITED
DECLARE
  o_med   ORDSYS.ORDImage;
  l_tmp   BLOB;
  l_tmpc  CLOB;
  l_t0    TIMESTAMP WITH TIME ZONE;
  l_dt    INTERVAL DAY(3) TO SECOND(6);
  l_code  NUMBER;
  l_text  VARCHAR2(32767);
  l_ms    NUMBER;
  l_vor   VARCHAR2(32767);
  l_nach  VARCHAR2(32767);
  l_aus   CLOB;
  l_blob  BLOB;
  l_clob  CLOB;
  v_p_bild ORDSYS.ORDIMAGE;
  FUNCTION a_lob(l BLOB) RETURN VARCHAR2 IS
  BEGIN
    IF l IS NULL THEN RETURN 'NULL'; END IF;
    RETURN DBMS_LOB.GETLENGTH(l) || ' Byte';
  END;
  FUNCTION a_clob(l CLOB) RETURN VARCHAR2 IS
  BEGIN
    IF l IS NULL THEN RETURN 'NULL'; END IF;
    RETURN DBMS_LOB.GETLENGTH(l) || ' Zeichen';
  END;
  FUNCTION a_bfile(f BFILE) RETURN VARCHAR2 IS
    l_d VARCHAR2(128);
    l_n VARCHAR2(4000);
  BEGIN
    IF f IS NULL THEN RETURN NULL; END IF;
    DBMS_LOB.FILEGETNAME(f, l_d, l_n);
    RETURN l_d || '/' || l_n;
  END;
  FUNCTION a_q(q ORDSYS.ORDSource) RETURN VARCHAR2 IS
  BEGIN
    IF q IS NULL THEN RETURN 'source=NULL'; END IF;
    RETURN 'source.srcType=' || q.srcType || CHR(10) || 'source.srcLocation=' || q.srcLocation
        || CHR(10) || 'source.srcName=' || q.srcName || CHR(10) || 'source.local=' || q.local
        || CHR(10) || 'source.updateTime=' || TO_CHAR(q.updateTime, 'YYYY-MM-DD HH24:MI:SS')
        || CHR(10) || 'source.localData=' || a_lob(q.localData);
  END;
  FUNCTION a_img(o ORDSYS.ORDImage) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'height=' || o.height || CHR(10) || 'width=' || o.width || CHR(10) || 'contentLength='
        || o.contentLength || CHR(10) || 'fileFormat=' || o.fileFormat || CHR(10) || 'contentFormat='
        || o.contentFormat || CHR(10) || 'compressionFormat=' || o.compressionFormat || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_aud(o ORDSYS.ORDAudio) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'description=' || o.description || CHR(10) || 'format=' || o.format || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || 'encoding=' || o.encoding || CHR(10)
        || 'numberOfChannels=' || o.numberOfChannels || CHR(10) || 'samplingRate=' || o.samplingRate
        || CHR(10) || 'sampleSize=' || o.sampleSize || CHR(10) || 'compressionType='
        || o.compressionType || CHR(10) || 'audioDuration=' || o.audioDuration || CHR(10)
        || 'comments=' || a_clob(o.comments) || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_vid(o ORDSYS.ORDVideo) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'description=' || o.description || CHR(10) || 'format=' || o.format || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || 'width=' || o.width || CHR(10) || 'height='
        || o.height || CHR(10) || 'frameResolution=' || o.frameResolution || CHR(10) || 'frameRate='
        || o.frameRate || CHR(10) || 'videoDuration=' || o.videoDuration || CHR(10)
        || 'numberOfFrames=' || o.numberOfFrames || CHR(10) || 'compressionType=' || o.compressionType
        || CHR(10) || 'numberOfColors=' || o.numberOfColors || CHR(10) || 'bitRate=' || o.bitRate
        || CHR(10) || 'comments=' || a_clob(o.comments) || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_doc(o ORDSYS.ORDDoc) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'format=' || o.format || CHR(10) || 'mimeType=' || o.mimeType || CHR(10)
        || 'contentLength=' || o.contentLength || CHR(10) || 'comments=' || a_clob(o.comments)
        || CHR(10) || a_q(o.source);
  END;
  PROCEDURE aus(n VARCHAR2, t VARCHAR2, w VARCHAR2) IS
  BEGIN
    DBMS_OUTPUT.PUT_LINE(n || ' (' || t || '): ' || NVL(w, 'NULL'));
  END;
BEGIN
  SELECT t.bild INTO o_med FROM ka_bild t WHERE t.medium_id = 1000;
  -- die Kopie: Inhalt und comments in temporaere LOBs, die Tabelle bleibt unberuehrt
  IF o_med.source IS NOT NULL AND o_med.source.localData IS NOT NULL THEN
    DBMS_LOB.CREATETEMPORARY(l_tmp, TRUE);
    IF DBMS_LOB.GETLENGTH(o_med.source.localData) > 0 THEN
      DBMS_LOB.COPY(l_tmp, o_med.source.localData, DBMS_LOB.GETLENGTH(o_med.source.localData));
    END IF;
    o_med.source.localData := l_tmp;
  END IF;
  v_p_bild := o_med;
  l_vor := a_img(v_p_bild);
  l_t0 := SYSTIMESTAMP;
  BEGIN
    ordx.ordx_image.set_properties(p_bild => v_p_bild);
  EXCEPTION
    WHEN OTHERS THEN
      l_code := SQLCODE;
      l_text := SQLERRM || CHR(10) || DBMS_UTILITY.FORMAT_ERROR_BACKTRACE;
  END;
  l_dt := SYSTIMESTAMP - l_t0;
  l_ms := EXTRACT(DAY FROM l_dt) * 86400000 + EXTRACT(HOUR FROM l_dt) * 3600000
          + EXTRACT(MINUTE FROM l_dt) * 60000 + EXTRACT(SECOND FROM l_dt) * 1000;
  l_nach := a_img(v_p_bild);
  BEGIN IF DBMS_LOB.ISTEMPORARY(l_tmp) = 1 THEN DBMS_LOB.FREETEMPORARY(l_tmp); END IF; EXCEPTION WHEN OTHERS THEN NULL; END;
  BEGIN IF DBMS_LOB.ISTEMPORARY(l_tmpc) = 1 THEN DBMS_LOB.FREETEMPORARY(l_tmpc); END IF; EXCEPTION WHEN OTHERS THEN NULL; END;
  DBMS_OUTPUT.PUT_LINE('Dauer: ' || ROUND(l_ms, 1) || ' ms');
  IF l_code IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('wirft ' || l_text); END IF;
  IF l_vor IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('vorher:' || CHR(10) || l_vor); END IF;
  IF l_nach IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('nachher:' || CHR(10) || l_nach); END IF;
END;
/
ROLLBACK;

-- 20:57:59 · B01 · set_properties(p_bild IN OUT ORDImage, p_ergebnis OUT VARCHAR2)
-- ORD_Studio · ORDX-Labor · ORDSYS ORDSYS.ORDImage.setProperties · B01
-- läuft auf einer Kopie des Objekts; danach ROLLBACK
SET SERVEROUTPUT ON SIZE UNLIMITED
DECLARE
  o_med   ORDSYS.ORDImage;
  l_tmp   BLOB;
  l_tmpc  CLOB;
  l_t0    TIMESTAMP WITH TIME ZONE;
  l_dt    INTERVAL DAY(3) TO SECOND(6);
  l_code  NUMBER;
  l_text  VARCHAR2(32767);
  l_ms    NUMBER;
  l_vor   VARCHAR2(32767);
  l_nach  VARCHAR2(32767);
  l_aus   CLOB;
  l_blob  BLOB;
  l_clob  CLOB;
  v_self  ORDSYS.ORDIMAGE;
  FUNCTION a_lob(l BLOB) RETURN VARCHAR2 IS
  BEGIN
    IF l IS NULL THEN RETURN 'NULL'; END IF;
    RETURN DBMS_LOB.GETLENGTH(l) || ' Byte';
  END;
  FUNCTION a_clob(l CLOB) RETURN VARCHAR2 IS
  BEGIN
    IF l IS NULL THEN RETURN 'NULL'; END IF;
    RETURN DBMS_LOB.GETLENGTH(l) || ' Zeichen';
  END;
  FUNCTION a_bfile(f BFILE) RETURN VARCHAR2 IS
    l_d VARCHAR2(128);
    l_n VARCHAR2(4000);
  BEGIN
    IF f IS NULL THEN RETURN NULL; END IF;
    DBMS_LOB.FILEGETNAME(f, l_d, l_n);
    RETURN l_d || '/' || l_n;
  END;
  FUNCTION a_q(q ORDSYS.ORDSource) RETURN VARCHAR2 IS
  BEGIN
    IF q IS NULL THEN RETURN 'source=NULL'; END IF;
    RETURN 'source.srcType=' || q.srcType || CHR(10) || 'source.srcLocation=' || q.srcLocation
        || CHR(10) || 'source.srcName=' || q.srcName || CHR(10) || 'source.local=' || q.local
        || CHR(10) || 'source.updateTime=' || TO_CHAR(q.updateTime, 'YYYY-MM-DD HH24:MI:SS')
        || CHR(10) || 'source.localData=' || a_lob(q.localData);
  END;
  FUNCTION a_img(o ORDSYS.ORDImage) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'height=' || o.height || CHR(10) || 'width=' || o.width || CHR(10) || 'contentLength='
        || o.contentLength || CHR(10) || 'fileFormat=' || o.fileFormat || CHR(10) || 'contentFormat='
        || o.contentFormat || CHR(10) || 'compressionFormat=' || o.compressionFormat || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_aud(o ORDSYS.ORDAudio) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'description=' || o.description || CHR(10) || 'format=' || o.format || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || 'encoding=' || o.encoding || CHR(10)
        || 'numberOfChannels=' || o.numberOfChannels || CHR(10) || 'samplingRate=' || o.samplingRate
        || CHR(10) || 'sampleSize=' || o.sampleSize || CHR(10) || 'compressionType='
        || o.compressionType || CHR(10) || 'audioDuration=' || o.audioDuration || CHR(10)
        || 'comments=' || a_clob(o.comments) || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_vid(o ORDSYS.ORDVideo) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'description=' || o.description || CHR(10) || 'format=' || o.format || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || 'width=' || o.width || CHR(10) || 'height='
        || o.height || CHR(10) || 'frameResolution=' || o.frameResolution || CHR(10) || 'frameRate='
        || o.frameRate || CHR(10) || 'videoDuration=' || o.videoDuration || CHR(10)
        || 'numberOfFrames=' || o.numberOfFrames || CHR(10) || 'compressionType=' || o.compressionType
        || CHR(10) || 'numberOfColors=' || o.numberOfColors || CHR(10) || 'bitRate=' || o.bitRate
        || CHR(10) || 'comments=' || a_clob(o.comments) || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_doc(o ORDSYS.ORDDoc) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'format=' || o.format || CHR(10) || 'mimeType=' || o.mimeType || CHR(10)
        || 'contentLength=' || o.contentLength || CHR(10) || 'comments=' || a_clob(o.comments)
        || CHR(10) || a_q(o.source);
  END;
  PROCEDURE aus(n VARCHAR2, t VARCHAR2, w VARCHAR2) IS
  BEGIN
    DBMS_OUTPUT.PUT_LINE(n || ' (' || t || '): ' || NVL(w, 'NULL'));
  END;
BEGIN
  SELECT t.bild INTO o_med FROM ka_bild t WHERE t.medium_id = 1000;
  -- die Kopie: Inhalt und comments in temporaere LOBs, die Tabelle bleibt unberuehrt
  IF o_med.source IS NOT NULL AND o_med.source.localData IS NOT NULL THEN
    DBMS_LOB.CREATETEMPORARY(l_tmp, TRUE);
    IF DBMS_LOB.GETLENGTH(o_med.source.localData) > 0 THEN
      DBMS_LOB.COPY(l_tmp, o_med.source.localData, DBMS_LOB.GETLENGTH(o_med.source.localData));
    END IF;
    o_med.source.localData := l_tmp;
  END IF;
  v_self := o_med;
  l_vor := a_img(v_self);
  l_t0 := SYSTIMESTAMP;
  BEGIN
    v_self.setProperties();
  EXCEPTION
    WHEN OTHERS THEN
      l_code := SQLCODE;
      l_text := SQLERRM || CHR(10) || DBMS_UTILITY.FORMAT_ERROR_BACKTRACE;
  END;
  l_dt := SYSTIMESTAMP - l_t0;
  l_ms := EXTRACT(DAY FROM l_dt) * 86400000 + EXTRACT(HOUR FROM l_dt) * 3600000
          + EXTRACT(MINUTE FROM l_dt) * 60000 + EXTRACT(SECOND FROM l_dt) * 1000;
  l_nach := a_img(v_self);
  BEGIN IF DBMS_LOB.ISTEMPORARY(l_tmp) = 1 THEN DBMS_LOB.FREETEMPORARY(l_tmp); END IF; EXCEPTION WHEN OTHERS THEN NULL; END;
  BEGIN IF DBMS_LOB.ISTEMPORARY(l_tmpc) = 1 THEN DBMS_LOB.FREETEMPORARY(l_tmpc); END IF; EXCEPTION WHEN OTHERS THEN NULL; END;
  DBMS_OUTPUT.PUT_LINE('Dauer: ' || ROUND(l_ms, 1) || ' ms');
  IF l_code IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('wirft ' || l_text); END IF;
  IF l_vor IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('vorher:' || CHR(10) || l_vor); END IF;
  IF l_nach IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('nachher:' || CHR(10) || l_nach); END IF;
END;
/
ROLLBACK;

-- ORD_Studio · ORDX-Labor · ORDX ordx.ordx_image.set_properties · B01
-- läuft auf einer Kopie des Objekts; danach ROLLBACK
SET SERVEROUTPUT ON SIZE UNLIMITED
DECLARE
  o_med   ORDSYS.ORDImage;
  l_tmp   BLOB;
  l_tmpc  CLOB;
  l_t0    TIMESTAMP WITH TIME ZONE;
  l_dt    INTERVAL DAY(3) TO SECOND(6);
  l_code  NUMBER;
  l_text  VARCHAR2(32767);
  l_ms    NUMBER;
  l_vor   VARCHAR2(32767);
  l_nach  VARCHAR2(32767);
  l_aus   CLOB;
  l_blob  BLOB;
  l_clob  CLOB;
  v_p_bild ORDSYS.ORDIMAGE;
  v_p_ergebnis VARCHAR2(32767);
  FUNCTION a_lob(l BLOB) RETURN VARCHAR2 IS
  BEGIN
    IF l IS NULL THEN RETURN 'NULL'; END IF;
    RETURN DBMS_LOB.GETLENGTH(l) || ' Byte';
  END;
  FUNCTION a_clob(l CLOB) RETURN VARCHAR2 IS
  BEGIN
    IF l IS NULL THEN RETURN 'NULL'; END IF;
    RETURN DBMS_LOB.GETLENGTH(l) || ' Zeichen';
  END;
  FUNCTION a_bfile(f BFILE) RETURN VARCHAR2 IS
    l_d VARCHAR2(128);
    l_n VARCHAR2(4000);
  BEGIN
    IF f IS NULL THEN RETURN NULL; END IF;
    DBMS_LOB.FILEGETNAME(f, l_d, l_n);
    RETURN l_d || '/' || l_n;
  END;
  FUNCTION a_q(q ORDSYS.ORDSource) RETURN VARCHAR2 IS
  BEGIN
    IF q IS NULL THEN RETURN 'source=NULL'; END IF;
    RETURN 'source.srcType=' || q.srcType || CHR(10) || 'source.srcLocation=' || q.srcLocation
        || CHR(10) || 'source.srcName=' || q.srcName || CHR(10) || 'source.local=' || q.local
        || CHR(10) || 'source.updateTime=' || TO_CHAR(q.updateTime, 'YYYY-MM-DD HH24:MI:SS')
        || CHR(10) || 'source.localData=' || a_lob(q.localData);
  END;
  FUNCTION a_img(o ORDSYS.ORDImage) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'height=' || o.height || CHR(10) || 'width=' || o.width || CHR(10) || 'contentLength='
        || o.contentLength || CHR(10) || 'fileFormat=' || o.fileFormat || CHR(10) || 'contentFormat='
        || o.contentFormat || CHR(10) || 'compressionFormat=' || o.compressionFormat || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_aud(o ORDSYS.ORDAudio) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'description=' || o.description || CHR(10) || 'format=' || o.format || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || 'encoding=' || o.encoding || CHR(10)
        || 'numberOfChannels=' || o.numberOfChannels || CHR(10) || 'samplingRate=' || o.samplingRate
        || CHR(10) || 'sampleSize=' || o.sampleSize || CHR(10) || 'compressionType='
        || o.compressionType || CHR(10) || 'audioDuration=' || o.audioDuration || CHR(10)
        || 'comments=' || a_clob(o.comments) || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_vid(o ORDSYS.ORDVideo) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'description=' || o.description || CHR(10) || 'format=' || o.format || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || 'width=' || o.width || CHR(10) || 'height='
        || o.height || CHR(10) || 'frameResolution=' || o.frameResolution || CHR(10) || 'frameRate='
        || o.frameRate || CHR(10) || 'videoDuration=' || o.videoDuration || CHR(10)
        || 'numberOfFrames=' || o.numberOfFrames || CHR(10) || 'compressionType=' || o.compressionType
        || CHR(10) || 'numberOfColors=' || o.numberOfColors || CHR(10) || 'bitRate=' || o.bitRate
        || CHR(10) || 'comments=' || a_clob(o.comments) || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_doc(o ORDSYS.ORDDoc) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'format=' || o.format || CHR(10) || 'mimeType=' || o.mimeType || CHR(10)
        || 'contentLength=' || o.contentLength || CHR(10) || 'comments=' || a_clob(o.comments)
        || CHR(10) || a_q(o.source);
  END;
  PROCEDURE aus(n VARCHAR2, t VARCHAR2, w VARCHAR2) IS
  BEGIN
    DBMS_OUTPUT.PUT_LINE(n || ' (' || t || '): ' || NVL(w, 'NULL'));
  END;
BEGIN
  SELECT t.bild INTO o_med FROM ka_bild t WHERE t.medium_id = 1000;
  -- die Kopie: Inhalt und comments in temporaere LOBs, die Tabelle bleibt unberuehrt
  IF o_med.source IS NOT NULL AND o_med.source.localData IS NOT NULL THEN
    DBMS_LOB.CREATETEMPORARY(l_tmp, TRUE);
    IF DBMS_LOB.GETLENGTH(o_med.source.localData) > 0 THEN
      DBMS_LOB.COPY(l_tmp, o_med.source.localData, DBMS_LOB.GETLENGTH(o_med.source.localData));
    END IF;
    o_med.source.localData := l_tmp;
  END IF;
  v_p_bild := o_med;
  l_vor := a_img(v_p_bild);
  l_t0 := SYSTIMESTAMP;
  BEGIN
    ordx.ordx_image.set_properties(p_bild => v_p_bild, p_ergebnis => v_p_ergebnis);
  EXCEPTION
    WHEN OTHERS THEN
      l_code := SQLCODE;
      l_text := SQLERRM || CHR(10) || DBMS_UTILITY.FORMAT_ERROR_BACKTRACE;
  END;
  l_dt := SYSTIMESTAMP - l_t0;
  l_ms := EXTRACT(DAY FROM l_dt) * 86400000 + EXTRACT(HOUR FROM l_dt) * 3600000
          + EXTRACT(MINUTE FROM l_dt) * 60000 + EXTRACT(SECOND FROM l_dt) * 1000;
  l_nach := a_img(v_p_bild);
  aus('p_ergebnis', 'VARCHAR2', v_p_ergebnis);
  BEGIN IF DBMS_LOB.ISTEMPORARY(l_tmp) = 1 THEN DBMS_LOB.FREETEMPORARY(l_tmp); END IF; EXCEPTION WHEN OTHERS THEN NULL; END;
  BEGIN IF DBMS_LOB.ISTEMPORARY(l_tmpc) = 1 THEN DBMS_LOB.FREETEMPORARY(l_tmpc); END IF; EXCEPTION WHEN OTHERS THEN NULL; END;
  DBMS_OUTPUT.PUT_LINE('Dauer: ' || ROUND(l_ms, 1) || ' ms');
  IF l_code IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('wirft ' || l_text); END IF;
  IF l_vor IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('vorher:' || CHR(10) || l_vor); END IF;
  IF l_nach IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('nachher:' || CHR(10) || l_nach); END IF;
END;
/
ROLLBACK;

-- 20:58:00 · B01 · get_height(p_bild IN ORDImage) → NUMBER
-- ORD_Studio · ORDX-Labor · ORDSYS ORDSYS.ORDImage.getHeight · B01
-- läuft auf einer Kopie des Objekts; danach ROLLBACK
SET SERVEROUTPUT ON SIZE UNLIMITED
DECLARE
  o_med   ORDSYS.ORDImage;
  l_tmp   BLOB;
  l_tmpc  CLOB;
  l_t0    TIMESTAMP WITH TIME ZONE;
  l_dt    INTERVAL DAY(3) TO SECOND(6);
  l_code  NUMBER;
  l_text  VARCHAR2(32767);
  l_ms    NUMBER;
  l_vor   VARCHAR2(32767);
  l_nach  VARCHAR2(32767);
  l_aus   CLOB;
  l_blob  BLOB;
  l_clob  CLOB;
  v_self  ORDSYS.ORDIMAGE;
  v_r     NUMBER;
  FUNCTION a_lob(l BLOB) RETURN VARCHAR2 IS
  BEGIN
    IF l IS NULL THEN RETURN 'NULL'; END IF;
    RETURN DBMS_LOB.GETLENGTH(l) || ' Byte';
  END;
  FUNCTION a_clob(l CLOB) RETURN VARCHAR2 IS
  BEGIN
    IF l IS NULL THEN RETURN 'NULL'; END IF;
    RETURN DBMS_LOB.GETLENGTH(l) || ' Zeichen';
  END;
  FUNCTION a_bfile(f BFILE) RETURN VARCHAR2 IS
    l_d VARCHAR2(128);
    l_n VARCHAR2(4000);
  BEGIN
    IF f IS NULL THEN RETURN NULL; END IF;
    DBMS_LOB.FILEGETNAME(f, l_d, l_n);
    RETURN l_d || '/' || l_n;
  END;
  FUNCTION a_q(q ORDSYS.ORDSource) RETURN VARCHAR2 IS
  BEGIN
    IF q IS NULL THEN RETURN 'source=NULL'; END IF;
    RETURN 'source.srcType=' || q.srcType || CHR(10) || 'source.srcLocation=' || q.srcLocation
        || CHR(10) || 'source.srcName=' || q.srcName || CHR(10) || 'source.local=' || q.local
        || CHR(10) || 'source.updateTime=' || TO_CHAR(q.updateTime, 'YYYY-MM-DD HH24:MI:SS')
        || CHR(10) || 'source.localData=' || a_lob(q.localData);
  END;
  FUNCTION a_img(o ORDSYS.ORDImage) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'height=' || o.height || CHR(10) || 'width=' || o.width || CHR(10) || 'contentLength='
        || o.contentLength || CHR(10) || 'fileFormat=' || o.fileFormat || CHR(10) || 'contentFormat='
        || o.contentFormat || CHR(10) || 'compressionFormat=' || o.compressionFormat || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_aud(o ORDSYS.ORDAudio) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'description=' || o.description || CHR(10) || 'format=' || o.format || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || 'encoding=' || o.encoding || CHR(10)
        || 'numberOfChannels=' || o.numberOfChannels || CHR(10) || 'samplingRate=' || o.samplingRate
        || CHR(10) || 'sampleSize=' || o.sampleSize || CHR(10) || 'compressionType='
        || o.compressionType || CHR(10) || 'audioDuration=' || o.audioDuration || CHR(10)
        || 'comments=' || a_clob(o.comments) || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_vid(o ORDSYS.ORDVideo) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'description=' || o.description || CHR(10) || 'format=' || o.format || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || 'width=' || o.width || CHR(10) || 'height='
        || o.height || CHR(10) || 'frameResolution=' || o.frameResolution || CHR(10) || 'frameRate='
        || o.frameRate || CHR(10) || 'videoDuration=' || o.videoDuration || CHR(10)
        || 'numberOfFrames=' || o.numberOfFrames || CHR(10) || 'compressionType=' || o.compressionType
        || CHR(10) || 'numberOfColors=' || o.numberOfColors || CHR(10) || 'bitRate=' || o.bitRate
        || CHR(10) || 'comments=' || a_clob(o.comments) || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_doc(o ORDSYS.ORDDoc) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'format=' || o.format || CHR(10) || 'mimeType=' || o.mimeType || CHR(10)
        || 'contentLength=' || o.contentLength || CHR(10) || 'comments=' || a_clob(o.comments)
        || CHR(10) || a_q(o.source);
  END;
  PROCEDURE aus(n VARCHAR2, t VARCHAR2, w VARCHAR2) IS
  BEGIN
    DBMS_OUTPUT.PUT_LINE(n || ' (' || t || '): ' || NVL(w, 'NULL'));
  END;
BEGIN
  SELECT t.bild INTO o_med FROM ka_bild t WHERE t.medium_id = 1000;
  -- die Kopie: Inhalt und comments in temporaere LOBs, die Tabelle bleibt unberuehrt
  IF o_med.source IS NOT NULL AND o_med.source.localData IS NOT NULL THEN
    DBMS_LOB.CREATETEMPORARY(l_tmp, TRUE);
    IF DBMS_LOB.GETLENGTH(o_med.source.localData) > 0 THEN
      DBMS_LOB.COPY(l_tmp, o_med.source.localData, DBMS_LOB.GETLENGTH(o_med.source.localData));
    END IF;
    o_med.source.localData := l_tmp;
  END IF;
  v_self := o_med;
  l_vor := a_img(v_self);
  l_t0 := SYSTIMESTAMP;
  BEGIN
    v_r := v_self.getHeight();
  EXCEPTION
    WHEN OTHERS THEN
      l_code := SQLCODE;
      l_text := SQLERRM || CHR(10) || DBMS_UTILITY.FORMAT_ERROR_BACKTRACE;
  END;
  l_dt := SYSTIMESTAMP - l_t0;
  l_ms := EXTRACT(DAY FROM l_dt) * 86400000 + EXTRACT(HOUR FROM l_dt) * 3600000
          + EXTRACT(MINUTE FROM l_dt) * 60000 + EXTRACT(SECOND FROM l_dt) * 1000;
  l_nach := a_img(v_self);
  aus('RETURN', 'NUMBER', TO_CHAR(v_r, 'TM9', 'NLS_NUMERIC_CHARACTERS=''.,'''));
  BEGIN IF DBMS_LOB.ISTEMPORARY(l_tmp) = 1 THEN DBMS_LOB.FREETEMPORARY(l_tmp); END IF; EXCEPTION WHEN OTHERS THEN NULL; END;
  BEGIN IF DBMS_LOB.ISTEMPORARY(l_tmpc) = 1 THEN DBMS_LOB.FREETEMPORARY(l_tmpc); END IF; EXCEPTION WHEN OTHERS THEN NULL; END;
  DBMS_OUTPUT.PUT_LINE('Dauer: ' || ROUND(l_ms, 1) || ' ms');
  IF l_code IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('wirft ' || l_text); END IF;
  IF l_vor IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('vorher:' || CHR(10) || l_vor); END IF;
  IF l_nach IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('nachher:' || CHR(10) || l_nach); END IF;
END;
/
ROLLBACK;

-- ORD_Studio · ORDX-Labor · ORDX ordx.ordx_image.get_height · B01
-- läuft auf einer Kopie des Objekts; danach ROLLBACK
SET SERVEROUTPUT ON SIZE UNLIMITED
DECLARE
  o_med   ORDSYS.ORDImage;
  l_tmp   BLOB;
  l_tmpc  CLOB;
  l_t0    TIMESTAMP WITH TIME ZONE;
  l_dt    INTERVAL DAY(3) TO SECOND(6);
  l_code  NUMBER;
  l_text  VARCHAR2(32767);
  l_ms    NUMBER;
  l_vor   VARCHAR2(32767);
  l_nach  VARCHAR2(32767);
  l_aus   CLOB;
  l_blob  BLOB;
  l_clob  CLOB;
  v_p_bild ORDSYS.ORDIMAGE;
  v_r     NUMBER;
  FUNCTION a_lob(l BLOB) RETURN VARCHAR2 IS
  BEGIN
    IF l IS NULL THEN RETURN 'NULL'; END IF;
    RETURN DBMS_LOB.GETLENGTH(l) || ' Byte';
  END;
  FUNCTION a_clob(l CLOB) RETURN VARCHAR2 IS
  BEGIN
    IF l IS NULL THEN RETURN 'NULL'; END IF;
    RETURN DBMS_LOB.GETLENGTH(l) || ' Zeichen';
  END;
  FUNCTION a_bfile(f BFILE) RETURN VARCHAR2 IS
    l_d VARCHAR2(128);
    l_n VARCHAR2(4000);
  BEGIN
    IF f IS NULL THEN RETURN NULL; END IF;
    DBMS_LOB.FILEGETNAME(f, l_d, l_n);
    RETURN l_d || '/' || l_n;
  END;
  FUNCTION a_q(q ORDSYS.ORDSource) RETURN VARCHAR2 IS
  BEGIN
    IF q IS NULL THEN RETURN 'source=NULL'; END IF;
    RETURN 'source.srcType=' || q.srcType || CHR(10) || 'source.srcLocation=' || q.srcLocation
        || CHR(10) || 'source.srcName=' || q.srcName || CHR(10) || 'source.local=' || q.local
        || CHR(10) || 'source.updateTime=' || TO_CHAR(q.updateTime, 'YYYY-MM-DD HH24:MI:SS')
        || CHR(10) || 'source.localData=' || a_lob(q.localData);
  END;
  FUNCTION a_img(o ORDSYS.ORDImage) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'height=' || o.height || CHR(10) || 'width=' || o.width || CHR(10) || 'contentLength='
        || o.contentLength || CHR(10) || 'fileFormat=' || o.fileFormat || CHR(10) || 'contentFormat='
        || o.contentFormat || CHR(10) || 'compressionFormat=' || o.compressionFormat || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_aud(o ORDSYS.ORDAudio) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'description=' || o.description || CHR(10) || 'format=' || o.format || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || 'encoding=' || o.encoding || CHR(10)
        || 'numberOfChannels=' || o.numberOfChannels || CHR(10) || 'samplingRate=' || o.samplingRate
        || CHR(10) || 'sampleSize=' || o.sampleSize || CHR(10) || 'compressionType='
        || o.compressionType || CHR(10) || 'audioDuration=' || o.audioDuration || CHR(10)
        || 'comments=' || a_clob(o.comments) || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_vid(o ORDSYS.ORDVideo) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'description=' || o.description || CHR(10) || 'format=' || o.format || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || 'width=' || o.width || CHR(10) || 'height='
        || o.height || CHR(10) || 'frameResolution=' || o.frameResolution || CHR(10) || 'frameRate='
        || o.frameRate || CHR(10) || 'videoDuration=' || o.videoDuration || CHR(10)
        || 'numberOfFrames=' || o.numberOfFrames || CHR(10) || 'compressionType=' || o.compressionType
        || CHR(10) || 'numberOfColors=' || o.numberOfColors || CHR(10) || 'bitRate=' || o.bitRate
        || CHR(10) || 'comments=' || a_clob(o.comments) || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_doc(o ORDSYS.ORDDoc) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'format=' || o.format || CHR(10) || 'mimeType=' || o.mimeType || CHR(10)
        || 'contentLength=' || o.contentLength || CHR(10) || 'comments=' || a_clob(o.comments)
        || CHR(10) || a_q(o.source);
  END;
  PROCEDURE aus(n VARCHAR2, t VARCHAR2, w VARCHAR2) IS
  BEGIN
    DBMS_OUTPUT.PUT_LINE(n || ' (' || t || '): ' || NVL(w, 'NULL'));
  END;
BEGIN
  SELECT t.bild INTO o_med FROM ka_bild t WHERE t.medium_id = 1000;
  -- die Kopie: Inhalt und comments in temporaere LOBs, die Tabelle bleibt unberuehrt
  IF o_med.source IS NOT NULL AND o_med.source.localData IS NOT NULL THEN
    DBMS_LOB.CREATETEMPORARY(l_tmp, TRUE);
    IF DBMS_LOB.GETLENGTH(o_med.source.localData) > 0 THEN
      DBMS_LOB.COPY(l_tmp, o_med.source.localData, DBMS_LOB.GETLENGTH(o_med.source.localData));
    END IF;
    o_med.source.localData := l_tmp;
  END IF;
  v_p_bild := o_med;
  l_vor := a_img(v_p_bild);
  l_t0 := SYSTIMESTAMP;
  BEGIN
    v_r := ordx.ordx_image.get_height(p_bild => v_p_bild);
  EXCEPTION
    WHEN OTHERS THEN
      l_code := SQLCODE;
      l_text := SQLERRM || CHR(10) || DBMS_UTILITY.FORMAT_ERROR_BACKTRACE;
  END;
  l_dt := SYSTIMESTAMP - l_t0;
  l_ms := EXTRACT(DAY FROM l_dt) * 86400000 + EXTRACT(HOUR FROM l_dt) * 3600000
          + EXTRACT(MINUTE FROM l_dt) * 60000 + EXTRACT(SECOND FROM l_dt) * 1000;
  l_nach := a_img(v_p_bild);
  aus('RETURN', 'NUMBER', TO_CHAR(v_r, 'TM9', 'NLS_NUMERIC_CHARACTERS=''.,'''));
  BEGIN IF DBMS_LOB.ISTEMPORARY(l_tmp) = 1 THEN DBMS_LOB.FREETEMPORARY(l_tmp); END IF; EXCEPTION WHEN OTHERS THEN NULL; END;
  BEGIN IF DBMS_LOB.ISTEMPORARY(l_tmpc) = 1 THEN DBMS_LOB.FREETEMPORARY(l_tmpc); END IF; EXCEPTION WHEN OTHERS THEN NULL; END;
  DBMS_OUTPUT.PUT_LINE('Dauer: ' || ROUND(l_ms, 1) || ' ms');
  IF l_code IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('wirft ' || l_text); END IF;
  IF l_vor IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('vorher:' || CHR(10) || l_vor); END IF;
  IF l_nach IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('nachher:' || CHR(10) || l_nach); END IF;
END;
/
ROLLBACK;

-- 20:58:00 · B01 · get_content(p_bild IN ORDImage) → BLOB
-- ORD_Studio · ORDX-Labor · ORDSYS ORDSYS.ORDImage.getContent · B01
-- läuft auf einer Kopie des Objekts; danach ROLLBACK
SET SERVEROUTPUT ON SIZE UNLIMITED
DECLARE
  o_med   ORDSYS.ORDImage;
  l_tmp   BLOB;
  l_tmpc  CLOB;
  l_t0    TIMESTAMP WITH TIME ZONE;
  l_dt    INTERVAL DAY(3) TO SECOND(6);
  l_code  NUMBER;
  l_text  VARCHAR2(32767);
  l_ms    NUMBER;
  l_vor   VARCHAR2(32767);
  l_nach  VARCHAR2(32767);
  l_aus   CLOB;
  l_blob  BLOB;
  l_clob  CLOB;
  v_self  ORDSYS.ORDIMAGE;
  v_r     BLOB;
  FUNCTION a_lob(l BLOB) RETURN VARCHAR2 IS
  BEGIN
    IF l IS NULL THEN RETURN 'NULL'; END IF;
    RETURN DBMS_LOB.GETLENGTH(l) || ' Byte';
  END;
  FUNCTION a_clob(l CLOB) RETURN VARCHAR2 IS
  BEGIN
    IF l IS NULL THEN RETURN 'NULL'; END IF;
    RETURN DBMS_LOB.GETLENGTH(l) || ' Zeichen';
  END;
  FUNCTION a_bfile(f BFILE) RETURN VARCHAR2 IS
    l_d VARCHAR2(128);
    l_n VARCHAR2(4000);
  BEGIN
    IF f IS NULL THEN RETURN NULL; END IF;
    DBMS_LOB.FILEGETNAME(f, l_d, l_n);
    RETURN l_d || '/' || l_n;
  END;
  FUNCTION a_q(q ORDSYS.ORDSource) RETURN VARCHAR2 IS
  BEGIN
    IF q IS NULL THEN RETURN 'source=NULL'; END IF;
    RETURN 'source.srcType=' || q.srcType || CHR(10) || 'source.srcLocation=' || q.srcLocation
        || CHR(10) || 'source.srcName=' || q.srcName || CHR(10) || 'source.local=' || q.local
        || CHR(10) || 'source.updateTime=' || TO_CHAR(q.updateTime, 'YYYY-MM-DD HH24:MI:SS')
        || CHR(10) || 'source.localData=' || a_lob(q.localData);
  END;
  FUNCTION a_img(o ORDSYS.ORDImage) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'height=' || o.height || CHR(10) || 'width=' || o.width || CHR(10) || 'contentLength='
        || o.contentLength || CHR(10) || 'fileFormat=' || o.fileFormat || CHR(10) || 'contentFormat='
        || o.contentFormat || CHR(10) || 'compressionFormat=' || o.compressionFormat || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_aud(o ORDSYS.ORDAudio) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'description=' || o.description || CHR(10) || 'format=' || o.format || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || 'encoding=' || o.encoding || CHR(10)
        || 'numberOfChannels=' || o.numberOfChannels || CHR(10) || 'samplingRate=' || o.samplingRate
        || CHR(10) || 'sampleSize=' || o.sampleSize || CHR(10) || 'compressionType='
        || o.compressionType || CHR(10) || 'audioDuration=' || o.audioDuration || CHR(10)
        || 'comments=' || a_clob(o.comments) || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_vid(o ORDSYS.ORDVideo) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'description=' || o.description || CHR(10) || 'format=' || o.format || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || 'width=' || o.width || CHR(10) || 'height='
        || o.height || CHR(10) || 'frameResolution=' || o.frameResolution || CHR(10) || 'frameRate='
        || o.frameRate || CHR(10) || 'videoDuration=' || o.videoDuration || CHR(10)
        || 'numberOfFrames=' || o.numberOfFrames || CHR(10) || 'compressionType=' || o.compressionType
        || CHR(10) || 'numberOfColors=' || o.numberOfColors || CHR(10) || 'bitRate=' || o.bitRate
        || CHR(10) || 'comments=' || a_clob(o.comments) || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_doc(o ORDSYS.ORDDoc) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'format=' || o.format || CHR(10) || 'mimeType=' || o.mimeType || CHR(10)
        || 'contentLength=' || o.contentLength || CHR(10) || 'comments=' || a_clob(o.comments)
        || CHR(10) || a_q(o.source);
  END;
  PROCEDURE aus(n VARCHAR2, t VARCHAR2, w VARCHAR2) IS
  BEGIN
    DBMS_OUTPUT.PUT_LINE(n || ' (' || t || '): ' || NVL(w, 'NULL'));
  END;
BEGIN
  SELECT t.bild INTO o_med FROM ka_bild t WHERE t.medium_id = 1000;
  -- die Kopie: Inhalt und comments in temporaere LOBs, die Tabelle bleibt unberuehrt
  IF o_med.source IS NOT NULL AND o_med.source.localData IS NOT NULL THEN
    DBMS_LOB.CREATETEMPORARY(l_tmp, TRUE);
    IF DBMS_LOB.GETLENGTH(o_med.source.localData) > 0 THEN
      DBMS_LOB.COPY(l_tmp, o_med.source.localData, DBMS_LOB.GETLENGTH(o_med.source.localData));
    END IF;
    o_med.source.localData := l_tmp;
  END IF;
  v_self := o_med;
  l_vor := a_img(v_self);
  l_t0 := SYSTIMESTAMP;
  BEGIN
    v_r := v_self.getContent();
  EXCEPTION
    WHEN OTHERS THEN
      l_code := SQLCODE;
      l_text := SQLERRM || CHR(10) || DBMS_UTILITY.FORMAT_ERROR_BACKTRACE;
  END;
  l_dt := SYSTIMESTAMP - l_t0;
  l_ms := EXTRACT(DAY FROM l_dt) * 86400000 + EXTRACT(HOUR FROM l_dt) * 3600000
          + EXTRACT(MINUTE FROM l_dt) * 60000 + EXTRACT(SECOND FROM l_dt) * 1000;
  l_nach := a_img(v_self);
  IF v_r IS NOT NULL AND l_blob IS NULL THEN
    DBMS_LOB.CREATETEMPORARY(l_blob, TRUE);
    IF DBMS_LOB.GETLENGTH(v_r) > 0 THEN
      DBMS_LOB.COPY(l_blob, v_r, DBMS_LOB.GETLENGTH(v_r));
    END IF;
  END IF;
  aus('RETURN', 'BLOB', a_lob(v_r));
  BEGIN IF DBMS_LOB.ISTEMPORARY(l_tmp) = 1 THEN DBMS_LOB.FREETEMPORARY(l_tmp); END IF; EXCEPTION WHEN OTHERS THEN NULL; END;
  BEGIN IF DBMS_LOB.ISTEMPORARY(l_tmpc) = 1 THEN DBMS_LOB.FREETEMPORARY(l_tmpc); END IF; EXCEPTION WHEN OTHERS THEN NULL; END;
  DBMS_OUTPUT.PUT_LINE('Dauer: ' || ROUND(l_ms, 1) || ' ms');
  IF l_code IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('wirft ' || l_text); END IF;
  IF l_vor IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('vorher:' || CHR(10) || l_vor); END IF;
  IF l_nach IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('nachher:' || CHR(10) || l_nach); END IF;
END;
/
ROLLBACK;

-- ORD_Studio · ORDX-Labor · ORDX ordx.ordx_image.get_content · B01
-- läuft auf einer Kopie des Objekts; danach ROLLBACK
SET SERVEROUTPUT ON SIZE UNLIMITED
DECLARE
  o_med   ORDSYS.ORDImage;
  l_tmp   BLOB;
  l_tmpc  CLOB;
  l_t0    TIMESTAMP WITH TIME ZONE;
  l_dt    INTERVAL DAY(3) TO SECOND(6);
  l_code  NUMBER;
  l_text  VARCHAR2(32767);
  l_ms    NUMBER;
  l_vor   VARCHAR2(32767);
  l_nach  VARCHAR2(32767);
  l_aus   CLOB;
  l_blob  BLOB;
  l_clob  CLOB;
  v_p_bild ORDSYS.ORDIMAGE;
  v_r     BLOB;
  FUNCTION a_lob(l BLOB) RETURN VARCHAR2 IS
  BEGIN
    IF l IS NULL THEN RETURN 'NULL'; END IF;
    RETURN DBMS_LOB.GETLENGTH(l) || ' Byte';
  END;
  FUNCTION a_clob(l CLOB) RETURN VARCHAR2 IS
  BEGIN
    IF l IS NULL THEN RETURN 'NULL'; END IF;
    RETURN DBMS_LOB.GETLENGTH(l) || ' Zeichen';
  END;
  FUNCTION a_bfile(f BFILE) RETURN VARCHAR2 IS
    l_d VARCHAR2(128);
    l_n VARCHAR2(4000);
  BEGIN
    IF f IS NULL THEN RETURN NULL; END IF;
    DBMS_LOB.FILEGETNAME(f, l_d, l_n);
    RETURN l_d || '/' || l_n;
  END;
  FUNCTION a_q(q ORDSYS.ORDSource) RETURN VARCHAR2 IS
  BEGIN
    IF q IS NULL THEN RETURN 'source=NULL'; END IF;
    RETURN 'source.srcType=' || q.srcType || CHR(10) || 'source.srcLocation=' || q.srcLocation
        || CHR(10) || 'source.srcName=' || q.srcName || CHR(10) || 'source.local=' || q.local
        || CHR(10) || 'source.updateTime=' || TO_CHAR(q.updateTime, 'YYYY-MM-DD HH24:MI:SS')
        || CHR(10) || 'source.localData=' || a_lob(q.localData);
  END;
  FUNCTION a_img(o ORDSYS.ORDImage) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'height=' || o.height || CHR(10) || 'width=' || o.width || CHR(10) || 'contentLength='
        || o.contentLength || CHR(10) || 'fileFormat=' || o.fileFormat || CHR(10) || 'contentFormat='
        || o.contentFormat || CHR(10) || 'compressionFormat=' || o.compressionFormat || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_aud(o ORDSYS.ORDAudio) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'description=' || o.description || CHR(10) || 'format=' || o.format || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || 'encoding=' || o.encoding || CHR(10)
        || 'numberOfChannels=' || o.numberOfChannels || CHR(10) || 'samplingRate=' || o.samplingRate
        || CHR(10) || 'sampleSize=' || o.sampleSize || CHR(10) || 'compressionType='
        || o.compressionType || CHR(10) || 'audioDuration=' || o.audioDuration || CHR(10)
        || 'comments=' || a_clob(o.comments) || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_vid(o ORDSYS.ORDVideo) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'description=' || o.description || CHR(10) || 'format=' || o.format || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || 'width=' || o.width || CHR(10) || 'height='
        || o.height || CHR(10) || 'frameResolution=' || o.frameResolution || CHR(10) || 'frameRate='
        || o.frameRate || CHR(10) || 'videoDuration=' || o.videoDuration || CHR(10)
        || 'numberOfFrames=' || o.numberOfFrames || CHR(10) || 'compressionType=' || o.compressionType
        || CHR(10) || 'numberOfColors=' || o.numberOfColors || CHR(10) || 'bitRate=' || o.bitRate
        || CHR(10) || 'comments=' || a_clob(o.comments) || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_doc(o ORDSYS.ORDDoc) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'format=' || o.format || CHR(10) || 'mimeType=' || o.mimeType || CHR(10)
        || 'contentLength=' || o.contentLength || CHR(10) || 'comments=' || a_clob(o.comments)
        || CHR(10) || a_q(o.source);
  END;
  PROCEDURE aus(n VARCHAR2, t VARCHAR2, w VARCHAR2) IS
  BEGIN
    DBMS_OUTPUT.PUT_LINE(n || ' (' || t || '): ' || NVL(w, 'NULL'));
  END;
BEGIN
  SELECT t.bild INTO o_med FROM ka_bild t WHERE t.medium_id = 1000;
  -- die Kopie: Inhalt und comments in temporaere LOBs, die Tabelle bleibt unberuehrt
  IF o_med.source IS NOT NULL AND o_med.source.localData IS NOT NULL THEN
    DBMS_LOB.CREATETEMPORARY(l_tmp, TRUE);
    IF DBMS_LOB.GETLENGTH(o_med.source.localData) > 0 THEN
      DBMS_LOB.COPY(l_tmp, o_med.source.localData, DBMS_LOB.GETLENGTH(o_med.source.localData));
    END IF;
    o_med.source.localData := l_tmp;
  END IF;
  v_p_bild := o_med;
  l_vor := a_img(v_p_bild);
  l_t0 := SYSTIMESTAMP;
  BEGIN
    v_r := ordx.ordx_image.get_content(p_bild => v_p_bild);
  EXCEPTION
    WHEN OTHERS THEN
      l_code := SQLCODE;
      l_text := SQLERRM || CHR(10) || DBMS_UTILITY.FORMAT_ERROR_BACKTRACE;
  END;
  l_dt := SYSTIMESTAMP - l_t0;
  l_ms := EXTRACT(DAY FROM l_dt) * 86400000 + EXTRACT(HOUR FROM l_dt) * 3600000
          + EXTRACT(MINUTE FROM l_dt) * 60000 + EXTRACT(SECOND FROM l_dt) * 1000;
  l_nach := a_img(v_p_bild);
  IF v_r IS NOT NULL AND l_blob IS NULL THEN
    DBMS_LOB.CREATETEMPORARY(l_blob, TRUE);
    IF DBMS_LOB.GETLENGTH(v_r) > 0 THEN
      DBMS_LOB.COPY(l_blob, v_r, DBMS_LOB.GETLENGTH(v_r));
    END IF;
  END IF;
  aus('RETURN', 'BLOB', a_lob(v_r));
  BEGIN IF DBMS_LOB.ISTEMPORARY(l_tmp) = 1 THEN DBMS_LOB.FREETEMPORARY(l_tmp); END IF; EXCEPTION WHEN OTHERS THEN NULL; END;
  BEGIN IF DBMS_LOB.ISTEMPORARY(l_tmpc) = 1 THEN DBMS_LOB.FREETEMPORARY(l_tmpc); END IF; EXCEPTION WHEN OTHERS THEN NULL; END;
  DBMS_OUTPUT.PUT_LINE('Dauer: ' || ROUND(l_ms, 1) || ' ms');
  IF l_code IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('wirft ' || l_text); END IF;
  IF l_vor IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('vorher:' || CHR(10) || l_vor); END IF;
  IF l_nach IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('nachher:' || CHR(10) || l_nach); END IF;
END;
/
ROLLBACK;

-- 20:58:00 · B01 · pruefen(p_bild IN ORDImage) → VARCHAR2
-- ORD_Studio · ORDX-Labor · ORDX ordx.ordx_image.pruefen · B01
-- läuft auf einer Kopie des Objekts; danach ROLLBACK
SET SERVEROUTPUT ON SIZE UNLIMITED
DECLARE
  o_med   ORDSYS.ORDImage;
  l_tmp   BLOB;
  l_tmpc  CLOB;
  l_t0    TIMESTAMP WITH TIME ZONE;
  l_dt    INTERVAL DAY(3) TO SECOND(6);
  l_code  NUMBER;
  l_text  VARCHAR2(32767);
  l_ms    NUMBER;
  l_vor   VARCHAR2(32767);
  l_nach  VARCHAR2(32767);
  l_aus   CLOB;
  l_blob  BLOB;
  l_clob  CLOB;
  v_p_bild ORDSYS.ORDIMAGE;
  v_r     VARCHAR2(32767);
  FUNCTION a_lob(l BLOB) RETURN VARCHAR2 IS
  BEGIN
    IF l IS NULL THEN RETURN 'NULL'; END IF;
    RETURN DBMS_LOB.GETLENGTH(l) || ' Byte';
  END;
  FUNCTION a_clob(l CLOB) RETURN VARCHAR2 IS
  BEGIN
    IF l IS NULL THEN RETURN 'NULL'; END IF;
    RETURN DBMS_LOB.GETLENGTH(l) || ' Zeichen';
  END;
  FUNCTION a_bfile(f BFILE) RETURN VARCHAR2 IS
    l_d VARCHAR2(128);
    l_n VARCHAR2(4000);
  BEGIN
    IF f IS NULL THEN RETURN NULL; END IF;
    DBMS_LOB.FILEGETNAME(f, l_d, l_n);
    RETURN l_d || '/' || l_n;
  END;
  FUNCTION a_q(q ORDSYS.ORDSource) RETURN VARCHAR2 IS
  BEGIN
    IF q IS NULL THEN RETURN 'source=NULL'; END IF;
    RETURN 'source.srcType=' || q.srcType || CHR(10) || 'source.srcLocation=' || q.srcLocation
        || CHR(10) || 'source.srcName=' || q.srcName || CHR(10) || 'source.local=' || q.local
        || CHR(10) || 'source.updateTime=' || TO_CHAR(q.updateTime, 'YYYY-MM-DD HH24:MI:SS')
        || CHR(10) || 'source.localData=' || a_lob(q.localData);
  END;
  FUNCTION a_img(o ORDSYS.ORDImage) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'height=' || o.height || CHR(10) || 'width=' || o.width || CHR(10) || 'contentLength='
        || o.contentLength || CHR(10) || 'fileFormat=' || o.fileFormat || CHR(10) || 'contentFormat='
        || o.contentFormat || CHR(10) || 'compressionFormat=' || o.compressionFormat || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_aud(o ORDSYS.ORDAudio) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'description=' || o.description || CHR(10) || 'format=' || o.format || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || 'encoding=' || o.encoding || CHR(10)
        || 'numberOfChannels=' || o.numberOfChannels || CHR(10) || 'samplingRate=' || o.samplingRate
        || CHR(10) || 'sampleSize=' || o.sampleSize || CHR(10) || 'compressionType='
        || o.compressionType || CHR(10) || 'audioDuration=' || o.audioDuration || CHR(10)
        || 'comments=' || a_clob(o.comments) || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_vid(o ORDSYS.ORDVideo) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'description=' || o.description || CHR(10) || 'format=' || o.format || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || 'width=' || o.width || CHR(10) || 'height='
        || o.height || CHR(10) || 'frameResolution=' || o.frameResolution || CHR(10) || 'frameRate='
        || o.frameRate || CHR(10) || 'videoDuration=' || o.videoDuration || CHR(10)
        || 'numberOfFrames=' || o.numberOfFrames || CHR(10) || 'compressionType=' || o.compressionType
        || CHR(10) || 'numberOfColors=' || o.numberOfColors || CHR(10) || 'bitRate=' || o.bitRate
        || CHR(10) || 'comments=' || a_clob(o.comments) || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_doc(o ORDSYS.ORDDoc) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'format=' || o.format || CHR(10) || 'mimeType=' || o.mimeType || CHR(10)
        || 'contentLength=' || o.contentLength || CHR(10) || 'comments=' || a_clob(o.comments)
        || CHR(10) || a_q(o.source);
  END;
  PROCEDURE aus(n VARCHAR2, t VARCHAR2, w VARCHAR2) IS
  BEGIN
    DBMS_OUTPUT.PUT_LINE(n || ' (' || t || '): ' || NVL(w, 'NULL'));
  END;
BEGIN
  SELECT t.bild INTO o_med FROM ka_bild t WHERE t.medium_id = 1000;
  -- die Kopie: Inhalt und comments in temporaere LOBs, die Tabelle bleibt unberuehrt
  IF o_med.source IS NOT NULL AND o_med.source.localData IS NOT NULL THEN
    DBMS_LOB.CREATETEMPORARY(l_tmp, TRUE);
    IF DBMS_LOB.GETLENGTH(o_med.source.localData) > 0 THEN
      DBMS_LOB.COPY(l_tmp, o_med.source.localData, DBMS_LOB.GETLENGTH(o_med.source.localData));
    END IF;
    o_med.source.localData := l_tmp;
  END IF;
  v_p_bild := o_med;
  l_vor := a_img(v_p_bild);
  l_t0 := SYSTIMESTAMP;
  BEGIN
    v_r := ordx.ordx_image.pruefen(p_bild => v_p_bild);
  EXCEPTION
    WHEN OTHERS THEN
      l_code := SQLCODE;
      l_text := SQLERRM || CHR(10) || DBMS_UTILITY.FORMAT_ERROR_BACKTRACE;
  END;
  l_dt := SYSTIMESTAMP - l_t0;
  l_ms := EXTRACT(DAY FROM l_dt) * 86400000 + EXTRACT(HOUR FROM l_dt) * 3600000
          + EXTRACT(MINUTE FROM l_dt) * 60000 + EXTRACT(SECOND FROM l_dt) * 1000;
  l_nach := a_img(v_p_bild);
  aus('RETURN', 'VARCHAR2', v_r);
  BEGIN IF DBMS_LOB.ISTEMPORARY(l_tmp) = 1 THEN DBMS_LOB.FREETEMPORARY(l_tmp); END IF; EXCEPTION WHEN OTHERS THEN NULL; END;
  BEGIN IF DBMS_LOB.ISTEMPORARY(l_tmpc) = 1 THEN DBMS_LOB.FREETEMPORARY(l_tmpc); END IF; EXCEPTION WHEN OTHERS THEN NULL; END;
  DBMS_OUTPUT.PUT_LINE('Dauer: ' || ROUND(l_ms, 1) || ' ms');
  IF l_code IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('wirft ' || l_text); END IF;
  IF l_vor IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('vorher:' || CHR(10) || l_vor); END IF;
  IF l_nach IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('nachher:' || CHR(10) || l_nach); END IF;
END;
/
ROLLBACK;

-- 20:58:00 · B01 · analysieren(p_quelle IN ORDSource, p_optionen IN VARCHAR2) → VARCHAR2
-- ORD_Studio · ORDX-Labor · ORDX ordx.ordx_format.analysieren · B01
-- läuft auf einer Kopie des Objekts; danach ROLLBACK
SET SERVEROUTPUT ON SIZE UNLIMITED
DECLARE
  o_med   ORDSYS.ORDImage;
  l_tmp   BLOB;
  l_tmpc  CLOB;
  l_t0    TIMESTAMP WITH TIME ZONE;
  l_dt    INTERVAL DAY(3) TO SECOND(6);
  l_code  NUMBER;
  l_text  VARCHAR2(32767);
  l_ms    NUMBER;
  l_vor   VARCHAR2(32767);
  l_nach  VARCHAR2(32767);
  l_aus   CLOB;
  l_blob  BLOB;
  l_clob  CLOB;
  v_p_quelle ORDSYS.ORDSOURCE;
  v_p_optionen VARCHAR2(32767);
  v_r     VARCHAR2(32767);
  FUNCTION a_lob(l BLOB) RETURN VARCHAR2 IS
  BEGIN
    IF l IS NULL THEN RETURN 'NULL'; END IF;
    RETURN DBMS_LOB.GETLENGTH(l) || ' Byte';
  END;
  FUNCTION a_clob(l CLOB) RETURN VARCHAR2 IS
  BEGIN
    IF l IS NULL THEN RETURN 'NULL'; END IF;
    RETURN DBMS_LOB.GETLENGTH(l) || ' Zeichen';
  END;
  FUNCTION a_bfile(f BFILE) RETURN VARCHAR2 IS
    l_d VARCHAR2(128);
    l_n VARCHAR2(4000);
  BEGIN
    IF f IS NULL THEN RETURN NULL; END IF;
    DBMS_LOB.FILEGETNAME(f, l_d, l_n);
    RETURN l_d || '/' || l_n;
  END;
  FUNCTION a_q(q ORDSYS.ORDSource) RETURN VARCHAR2 IS
  BEGIN
    IF q IS NULL THEN RETURN 'source=NULL'; END IF;
    RETURN 'source.srcType=' || q.srcType || CHR(10) || 'source.srcLocation=' || q.srcLocation
        || CHR(10) || 'source.srcName=' || q.srcName || CHR(10) || 'source.local=' || q.local
        || CHR(10) || 'source.updateTime=' || TO_CHAR(q.updateTime, 'YYYY-MM-DD HH24:MI:SS')
        || CHR(10) || 'source.localData=' || a_lob(q.localData);
  END;
  FUNCTION a_img(o ORDSYS.ORDImage) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'height=' || o.height || CHR(10) || 'width=' || o.width || CHR(10) || 'contentLength='
        || o.contentLength || CHR(10) || 'fileFormat=' || o.fileFormat || CHR(10) || 'contentFormat='
        || o.contentFormat || CHR(10) || 'compressionFormat=' || o.compressionFormat || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_aud(o ORDSYS.ORDAudio) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'description=' || o.description || CHR(10) || 'format=' || o.format || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || 'encoding=' || o.encoding || CHR(10)
        || 'numberOfChannels=' || o.numberOfChannels || CHR(10) || 'samplingRate=' || o.samplingRate
        || CHR(10) || 'sampleSize=' || o.sampleSize || CHR(10) || 'compressionType='
        || o.compressionType || CHR(10) || 'audioDuration=' || o.audioDuration || CHR(10)
        || 'comments=' || a_clob(o.comments) || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_vid(o ORDSYS.ORDVideo) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'description=' || o.description || CHR(10) || 'format=' || o.format || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || 'width=' || o.width || CHR(10) || 'height='
        || o.height || CHR(10) || 'frameResolution=' || o.frameResolution || CHR(10) || 'frameRate='
        || o.frameRate || CHR(10) || 'videoDuration=' || o.videoDuration || CHR(10)
        || 'numberOfFrames=' || o.numberOfFrames || CHR(10) || 'compressionType=' || o.compressionType
        || CHR(10) || 'numberOfColors=' || o.numberOfColors || CHR(10) || 'bitRate=' || o.bitRate
        || CHR(10) || 'comments=' || a_clob(o.comments) || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_doc(o ORDSYS.ORDDoc) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'format=' || o.format || CHR(10) || 'mimeType=' || o.mimeType || CHR(10)
        || 'contentLength=' || o.contentLength || CHR(10) || 'comments=' || a_clob(o.comments)
        || CHR(10) || a_q(o.source);
  END;
  PROCEDURE aus(n VARCHAR2, t VARCHAR2, w VARCHAR2) IS
  BEGIN
    DBMS_OUTPUT.PUT_LINE(n || ' (' || t || '): ' || NVL(w, 'NULL'));
  END;
BEGIN
  SELECT t.bild INTO o_med FROM ka_bild t WHERE t.medium_id = 1000;
  -- die Kopie: Inhalt und comments in temporaere LOBs, die Tabelle bleibt unberuehrt
  IF o_med.source IS NOT NULL AND o_med.source.localData IS NOT NULL THEN
    DBMS_LOB.CREATETEMPORARY(l_tmp, TRUE);
    IF DBMS_LOB.GETLENGTH(o_med.source.localData) > 0 THEN
      DBMS_LOB.COPY(l_tmp, o_med.source.localData, DBMS_LOB.GETLENGTH(o_med.source.localData));
    END IF;
    o_med.source.localData := l_tmp;
  END IF;
  v_p_quelle := o_med.source;
  v_p_optionen := 'tiefe=tief';
  l_vor := a_q(v_p_quelle);
  l_t0 := SYSTIMESTAMP;
  BEGIN
    v_r := ordx.ordx_format.analysieren(p_quelle => v_p_quelle, p_optionen => v_p_optionen);
  EXCEPTION
    WHEN OTHERS THEN
      l_code := SQLCODE;
      l_text := SQLERRM || CHR(10) || DBMS_UTILITY.FORMAT_ERROR_BACKTRACE;
  END;
  l_dt := SYSTIMESTAMP - l_t0;
  l_ms := EXTRACT(DAY FROM l_dt) * 86400000 + EXTRACT(HOUR FROM l_dt) * 3600000
          + EXTRACT(MINUTE FROM l_dt) * 60000 + EXTRACT(SECOND FROM l_dt) * 1000;
  l_nach := a_q(v_p_quelle);
  aus('RETURN', 'VARCHAR2', v_r);
  BEGIN IF DBMS_LOB.ISTEMPORARY(l_tmp) = 1 THEN DBMS_LOB.FREETEMPORARY(l_tmp); END IF; EXCEPTION WHEN OTHERS THEN NULL; END;
  BEGIN IF DBMS_LOB.ISTEMPORARY(l_tmpc) = 1 THEN DBMS_LOB.FREETEMPORARY(l_tmpc); END IF; EXCEPTION WHEN OTHERS THEN NULL; END;
  DBMS_OUTPUT.PUT_LINE('Dauer: ' || ROUND(l_ms, 1) || ' ms');
  IF l_code IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('wirft ' || l_text); END IF;
  IF l_vor IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('vorher:' || CHR(10) || l_vor); END IF;
  IF l_nach IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('nachher:' || CHR(10) || l_nach); END IF;
END;
/
ROLLBACK;

-- 20:58:00 · B01 · aufruf(p_text IN VARCHAR2)
-- ORD_Studio · ORDX-Labor · ORDX ordx.ordx_fehler.aufruf · B01
-- läuft auf einer Kopie des Objekts; danach ROLLBACK
SET SERVEROUTPUT ON SIZE UNLIMITED
DECLARE
  o_med   ORDSYS.ORDImage;
  l_tmp   BLOB;
  l_tmpc  CLOB;
  l_t0    TIMESTAMP WITH TIME ZONE;
  l_dt    INTERVAL DAY(3) TO SECOND(6);
  l_code  NUMBER;
  l_text  VARCHAR2(32767);
  l_ms    NUMBER;
  l_vor   VARCHAR2(32767);
  l_nach  VARCHAR2(32767);
  l_aus   CLOB;
  l_blob  BLOB;
  l_clob  CLOB;
  v_p_text VARCHAR2(32767);
  FUNCTION a_lob(l BLOB) RETURN VARCHAR2 IS
  BEGIN
    IF l IS NULL THEN RETURN 'NULL'; END IF;
    RETURN DBMS_LOB.GETLENGTH(l) || ' Byte';
  END;
  FUNCTION a_clob(l CLOB) RETURN VARCHAR2 IS
  BEGIN
    IF l IS NULL THEN RETURN 'NULL'; END IF;
    RETURN DBMS_LOB.GETLENGTH(l) || ' Zeichen';
  END;
  FUNCTION a_bfile(f BFILE) RETURN VARCHAR2 IS
    l_d VARCHAR2(128);
    l_n VARCHAR2(4000);
  BEGIN
    IF f IS NULL THEN RETURN NULL; END IF;
    DBMS_LOB.FILEGETNAME(f, l_d, l_n);
    RETURN l_d || '/' || l_n;
  END;
  FUNCTION a_q(q ORDSYS.ORDSource) RETURN VARCHAR2 IS
  BEGIN
    IF q IS NULL THEN RETURN 'source=NULL'; END IF;
    RETURN 'source.srcType=' || q.srcType || CHR(10) || 'source.srcLocation=' || q.srcLocation
        || CHR(10) || 'source.srcName=' || q.srcName || CHR(10) || 'source.local=' || q.local
        || CHR(10) || 'source.updateTime=' || TO_CHAR(q.updateTime, 'YYYY-MM-DD HH24:MI:SS')
        || CHR(10) || 'source.localData=' || a_lob(q.localData);
  END;
  FUNCTION a_img(o ORDSYS.ORDImage) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'height=' || o.height || CHR(10) || 'width=' || o.width || CHR(10) || 'contentLength='
        || o.contentLength || CHR(10) || 'fileFormat=' || o.fileFormat || CHR(10) || 'contentFormat='
        || o.contentFormat || CHR(10) || 'compressionFormat=' || o.compressionFormat || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_aud(o ORDSYS.ORDAudio) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'description=' || o.description || CHR(10) || 'format=' || o.format || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || 'encoding=' || o.encoding || CHR(10)
        || 'numberOfChannels=' || o.numberOfChannels || CHR(10) || 'samplingRate=' || o.samplingRate
        || CHR(10) || 'sampleSize=' || o.sampleSize || CHR(10) || 'compressionType='
        || o.compressionType || CHR(10) || 'audioDuration=' || o.audioDuration || CHR(10)
        || 'comments=' || a_clob(o.comments) || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_vid(o ORDSYS.ORDVideo) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'description=' || o.description || CHR(10) || 'format=' || o.format || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || 'width=' || o.width || CHR(10) || 'height='
        || o.height || CHR(10) || 'frameResolution=' || o.frameResolution || CHR(10) || 'frameRate='
        || o.frameRate || CHR(10) || 'videoDuration=' || o.videoDuration || CHR(10)
        || 'numberOfFrames=' || o.numberOfFrames || CHR(10) || 'compressionType=' || o.compressionType
        || CHR(10) || 'numberOfColors=' || o.numberOfColors || CHR(10) || 'bitRate=' || o.bitRate
        || CHR(10) || 'comments=' || a_clob(o.comments) || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_doc(o ORDSYS.ORDDoc) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'format=' || o.format || CHR(10) || 'mimeType=' || o.mimeType || CHR(10)
        || 'contentLength=' || o.contentLength || CHR(10) || 'comments=' || a_clob(o.comments)
        || CHR(10) || a_q(o.source);
  END;
  PROCEDURE aus(n VARCHAR2, t VARCHAR2, w VARCHAR2) IS
  BEGIN
    DBMS_OUTPUT.PUT_LINE(n || ' (' || t || '): ' || NVL(w, 'NULL'));
  END;
BEGIN
  SELECT t.bild INTO o_med FROM ka_bild t WHERE t.medium_id = 1000;
  -- die Kopie: Inhalt und comments in temporaere LOBs, die Tabelle bleibt unberuehrt
  IF o_med.source IS NOT NULL AND o_med.source.localData IS NOT NULL THEN
    DBMS_LOB.CREATETEMPORARY(l_tmp, TRUE);
    IF DBMS_LOB.GETLENGTH(o_med.source.localData) > 0 THEN
      DBMS_LOB.COPY(l_tmp, o_med.source.localData, DBMS_LOB.GETLENGTH(o_med.source.localData));
    END IF;
    o_med.source.localData := l_tmp;
  END IF;
  v_p_text := 'Probe aus dem Labor';
  l_t0 := SYSTIMESTAMP;
  BEGIN
    ordx.ordx_fehler.aufruf(p_text => v_p_text);
  EXCEPTION
    WHEN OTHERS THEN
      l_code := SQLCODE;
      l_text := SQLERRM || CHR(10) || DBMS_UTILITY.FORMAT_ERROR_BACKTRACE;
  END;
  l_dt := SYSTIMESTAMP - l_t0;
  l_ms := EXTRACT(DAY FROM l_dt) * 86400000 + EXTRACT(HOUR FROM l_dt) * 3600000
          + EXTRACT(MINUTE FROM l_dt) * 60000 + EXTRACT(SECOND FROM l_dt) * 1000;
  BEGIN IF DBMS_LOB.ISTEMPORARY(l_tmp) = 1 THEN DBMS_LOB.FREETEMPORARY(l_tmp); END IF; EXCEPTION WHEN OTHERS THEN NULL; END;
  BEGIN IF DBMS_LOB.ISTEMPORARY(l_tmpc) = 1 THEN DBMS_LOB.FREETEMPORARY(l_tmpc); END IF; EXCEPTION WHEN OTHERS THEN NULL; END;
  DBMS_OUTPUT.PUT_LINE('Dauer: ' || ROUND(l_ms, 1) || ' ms');
  IF l_code IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('wirft ' || l_text); END IF;
  IF l_vor IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('vorher:' || CHR(10) || l_vor); END IF;
  IF l_nach IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('nachher:' || CHR(10) || l_nach); END IF;
END;
/
ROLLBACK;

-- 20:58:00 · B01 · si_get_thmbnl(p_image IN BLOB) → BLOB
-- ORD_Studio · ORDX-Labor · ORDX ordx.ordx_si.si_get_thmbnl · B01
-- läuft auf einer Kopie des Objekts; danach ROLLBACK
SET SERVEROUTPUT ON SIZE UNLIMITED
DECLARE
  o_med   ORDSYS.ORDImage;
  l_tmp   BLOB;
  l_tmpc  CLOB;
  l_t0    TIMESTAMP WITH TIME ZONE;
  l_dt    INTERVAL DAY(3) TO SECOND(6);
  l_code  NUMBER;
  l_text  VARCHAR2(32767);
  l_ms    NUMBER;
  l_vor   VARCHAR2(32767);
  l_nach  VARCHAR2(32767);
  l_aus   CLOB;
  l_blob  BLOB;
  l_clob  CLOB;
  v_p_image BLOB;
  v_r     BLOB;
  FUNCTION a_lob(l BLOB) RETURN VARCHAR2 IS
  BEGIN
    IF l IS NULL THEN RETURN 'NULL'; END IF;
    RETURN DBMS_LOB.GETLENGTH(l) || ' Byte';
  END;
  FUNCTION a_clob(l CLOB) RETURN VARCHAR2 IS
  BEGIN
    IF l IS NULL THEN RETURN 'NULL'; END IF;
    RETURN DBMS_LOB.GETLENGTH(l) || ' Zeichen';
  END;
  FUNCTION a_bfile(f BFILE) RETURN VARCHAR2 IS
    l_d VARCHAR2(128);
    l_n VARCHAR2(4000);
  BEGIN
    IF f IS NULL THEN RETURN NULL; END IF;
    DBMS_LOB.FILEGETNAME(f, l_d, l_n);
    RETURN l_d || '/' || l_n;
  END;
  FUNCTION a_q(q ORDSYS.ORDSource) RETURN VARCHAR2 IS
  BEGIN
    IF q IS NULL THEN RETURN 'source=NULL'; END IF;
    RETURN 'source.srcType=' || q.srcType || CHR(10) || 'source.srcLocation=' || q.srcLocation
        || CHR(10) || 'source.srcName=' || q.srcName || CHR(10) || 'source.local=' || q.local
        || CHR(10) || 'source.updateTime=' || TO_CHAR(q.updateTime, 'YYYY-MM-DD HH24:MI:SS')
        || CHR(10) || 'source.localData=' || a_lob(q.localData);
  END;
  FUNCTION a_img(o ORDSYS.ORDImage) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'height=' || o.height || CHR(10) || 'width=' || o.width || CHR(10) || 'contentLength='
        || o.contentLength || CHR(10) || 'fileFormat=' || o.fileFormat || CHR(10) || 'contentFormat='
        || o.contentFormat || CHR(10) || 'compressionFormat=' || o.compressionFormat || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_aud(o ORDSYS.ORDAudio) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'description=' || o.description || CHR(10) || 'format=' || o.format || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || 'encoding=' || o.encoding || CHR(10)
        || 'numberOfChannels=' || o.numberOfChannels || CHR(10) || 'samplingRate=' || o.samplingRate
        || CHR(10) || 'sampleSize=' || o.sampleSize || CHR(10) || 'compressionType='
        || o.compressionType || CHR(10) || 'audioDuration=' || o.audioDuration || CHR(10)
        || 'comments=' || a_clob(o.comments) || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_vid(o ORDSYS.ORDVideo) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'description=' || o.description || CHR(10) || 'format=' || o.format || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || 'width=' || o.width || CHR(10) || 'height='
        || o.height || CHR(10) || 'frameResolution=' || o.frameResolution || CHR(10) || 'frameRate='
        || o.frameRate || CHR(10) || 'videoDuration=' || o.videoDuration || CHR(10)
        || 'numberOfFrames=' || o.numberOfFrames || CHR(10) || 'compressionType=' || o.compressionType
        || CHR(10) || 'numberOfColors=' || o.numberOfColors || CHR(10) || 'bitRate=' || o.bitRate
        || CHR(10) || 'comments=' || a_clob(o.comments) || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_doc(o ORDSYS.ORDDoc) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'format=' || o.format || CHR(10) || 'mimeType=' || o.mimeType || CHR(10)
        || 'contentLength=' || o.contentLength || CHR(10) || 'comments=' || a_clob(o.comments)
        || CHR(10) || a_q(o.source);
  END;
  PROCEDURE aus(n VARCHAR2, t VARCHAR2, w VARCHAR2) IS
  BEGIN
    DBMS_OUTPUT.PUT_LINE(n || ' (' || t || '): ' || NVL(w, 'NULL'));
  END;
BEGIN
  SELECT t.bild INTO o_med FROM ka_bild t WHERE t.medium_id = 1000;
  -- die Kopie: Inhalt und comments in temporaere LOBs, die Tabelle bleibt unberuehrt
  IF o_med.source IS NOT NULL AND o_med.source.localData IS NOT NULL THEN
    DBMS_LOB.CREATETEMPORARY(l_tmp, TRUE);
    IF DBMS_LOB.GETLENGTH(o_med.source.localData) > 0 THEN
      DBMS_LOB.COPY(l_tmp, o_med.source.localData, DBMS_LOB.GETLENGTH(o_med.source.localData));
    END IF;
    o_med.source.localData := l_tmp;
  END IF;
  v_p_image := o_med.source.localData;
  l_t0 := SYSTIMESTAMP;
  BEGIN
    v_r := ordx.ordx_si.si_get_thmbnl(p_image => v_p_image);
  EXCEPTION
    WHEN OTHERS THEN
      l_code := SQLCODE;
      l_text := SQLERRM || CHR(10) || DBMS_UTILITY.FORMAT_ERROR_BACKTRACE;
  END;
  l_dt := SYSTIMESTAMP - l_t0;
  l_ms := EXTRACT(DAY FROM l_dt) * 86400000 + EXTRACT(HOUR FROM l_dt) * 3600000
          + EXTRACT(MINUTE FROM l_dt) * 60000 + EXTRACT(SECOND FROM l_dt) * 1000;
  IF v_r IS NOT NULL AND l_blob IS NULL THEN
    DBMS_LOB.CREATETEMPORARY(l_blob, TRUE);
    IF DBMS_LOB.GETLENGTH(v_r) > 0 THEN
      DBMS_LOB.COPY(l_blob, v_r, DBMS_LOB.GETLENGTH(v_r));
    END IF;
  END IF;
  aus('RETURN', 'BLOB', a_lob(v_r));
  BEGIN IF DBMS_LOB.ISTEMPORARY(l_tmp) = 1 THEN DBMS_LOB.FREETEMPORARY(l_tmp); END IF; EXCEPTION WHEN OTHERS THEN NULL; END;
  BEGIN IF DBMS_LOB.ISTEMPORARY(l_tmpc) = 1 THEN DBMS_LOB.FREETEMPORARY(l_tmpc); END IF; EXCEPTION WHEN OTHERS THEN NULL; END;
  DBMS_OUTPUT.PUT_LINE('Dauer: ' || ROUND(l_ms, 1) || ' ms');
  IF l_code IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('wirft ' || l_text); END IF;
  IF l_vor IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('vorher:' || CHR(10) || l_vor); END IF;
  IF l_nach IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('nachher:' || CHR(10) || l_nach); END IF;
END;
/
ROLLBACK;

-- 20:58:01 · B01 · si_get_sized_thmbnl(p_image IN BLOB, p_height IN NUMBER, p_width IN NUMBER) → BLOB
-- ORD_Studio · ORDX-Labor · ORDX ordx.ordx_si.si_get_sized_thmbnl · B01
-- läuft auf einer Kopie des Objekts; danach ROLLBACK
SET SERVEROUTPUT ON SIZE UNLIMITED
DECLARE
  o_med   ORDSYS.ORDImage;
  l_tmp   BLOB;
  l_tmpc  CLOB;
  l_t0    TIMESTAMP WITH TIME ZONE;
  l_dt    INTERVAL DAY(3) TO SECOND(6);
  l_code  NUMBER;
  l_text  VARCHAR2(32767);
  l_ms    NUMBER;
  l_vor   VARCHAR2(32767);
  l_nach  VARCHAR2(32767);
  l_aus   CLOB;
  l_blob  BLOB;
  l_clob  CLOB;
  v_p_image BLOB;
  v_p_height NUMBER;
  v_p_width NUMBER;
  v_r     BLOB;
  FUNCTION a_lob(l BLOB) RETURN VARCHAR2 IS
  BEGIN
    IF l IS NULL THEN RETURN 'NULL'; END IF;
    RETURN DBMS_LOB.GETLENGTH(l) || ' Byte';
  END;
  FUNCTION a_clob(l CLOB) RETURN VARCHAR2 IS
  BEGIN
    IF l IS NULL THEN RETURN 'NULL'; END IF;
    RETURN DBMS_LOB.GETLENGTH(l) || ' Zeichen';
  END;
  FUNCTION a_bfile(f BFILE) RETURN VARCHAR2 IS
    l_d VARCHAR2(128);
    l_n VARCHAR2(4000);
  BEGIN
    IF f IS NULL THEN RETURN NULL; END IF;
    DBMS_LOB.FILEGETNAME(f, l_d, l_n);
    RETURN l_d || '/' || l_n;
  END;
  FUNCTION a_q(q ORDSYS.ORDSource) RETURN VARCHAR2 IS
  BEGIN
    IF q IS NULL THEN RETURN 'source=NULL'; END IF;
    RETURN 'source.srcType=' || q.srcType || CHR(10) || 'source.srcLocation=' || q.srcLocation
        || CHR(10) || 'source.srcName=' || q.srcName || CHR(10) || 'source.local=' || q.local
        || CHR(10) || 'source.updateTime=' || TO_CHAR(q.updateTime, 'YYYY-MM-DD HH24:MI:SS')
        || CHR(10) || 'source.localData=' || a_lob(q.localData);
  END;
  FUNCTION a_img(o ORDSYS.ORDImage) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'height=' || o.height || CHR(10) || 'width=' || o.width || CHR(10) || 'contentLength='
        || o.contentLength || CHR(10) || 'fileFormat=' || o.fileFormat || CHR(10) || 'contentFormat='
        || o.contentFormat || CHR(10) || 'compressionFormat=' || o.compressionFormat || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_aud(o ORDSYS.ORDAudio) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'description=' || o.description || CHR(10) || 'format=' || o.format || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || 'encoding=' || o.encoding || CHR(10)
        || 'numberOfChannels=' || o.numberOfChannels || CHR(10) || 'samplingRate=' || o.samplingRate
        || CHR(10) || 'sampleSize=' || o.sampleSize || CHR(10) || 'compressionType='
        || o.compressionType || CHR(10) || 'audioDuration=' || o.audioDuration || CHR(10)
        || 'comments=' || a_clob(o.comments) || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_vid(o ORDSYS.ORDVideo) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'description=' || o.description || CHR(10) || 'format=' || o.format || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || 'width=' || o.width || CHR(10) || 'height='
        || o.height || CHR(10) || 'frameResolution=' || o.frameResolution || CHR(10) || 'frameRate='
        || o.frameRate || CHR(10) || 'videoDuration=' || o.videoDuration || CHR(10)
        || 'numberOfFrames=' || o.numberOfFrames || CHR(10) || 'compressionType=' || o.compressionType
        || CHR(10) || 'numberOfColors=' || o.numberOfColors || CHR(10) || 'bitRate=' || o.bitRate
        || CHR(10) || 'comments=' || a_clob(o.comments) || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_doc(o ORDSYS.ORDDoc) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'format=' || o.format || CHR(10) || 'mimeType=' || o.mimeType || CHR(10)
        || 'contentLength=' || o.contentLength || CHR(10) || 'comments=' || a_clob(o.comments)
        || CHR(10) || a_q(o.source);
  END;
  PROCEDURE aus(n VARCHAR2, t VARCHAR2, w VARCHAR2) IS
  BEGIN
    DBMS_OUTPUT.PUT_LINE(n || ' (' || t || '): ' || NVL(w, 'NULL'));
  END;
BEGIN
  SELECT t.bild INTO o_med FROM ka_bild t WHERE t.medium_id = 1000;
  -- die Kopie: Inhalt und comments in temporaere LOBs, die Tabelle bleibt unberuehrt
  IF o_med.source IS NOT NULL AND o_med.source.localData IS NOT NULL THEN
    DBMS_LOB.CREATETEMPORARY(l_tmp, TRUE);
    IF DBMS_LOB.GETLENGTH(o_med.source.localData) > 0 THEN
      DBMS_LOB.COPY(l_tmp, o_med.source.localData, DBMS_LOB.GETLENGTH(o_med.source.localData));
    END IF;
    o_med.source.localData := l_tmp;
  END IF;
  v_p_image := o_med.source.localData;
  v_p_height := 60;
  v_p_width := 100;
  l_t0 := SYSTIMESTAMP;
  BEGIN
    v_r := ordx.ordx_si.si_get_sized_thmbnl(p_image => v_p_image, p_height => v_p_height, p_width => v_p_width);
  EXCEPTION
    WHEN OTHERS THEN
      l_code := SQLCODE;
      l_text := SQLERRM || CHR(10) || DBMS_UTILITY.FORMAT_ERROR_BACKTRACE;
  END;
  l_dt := SYSTIMESTAMP - l_t0;
  l_ms := EXTRACT(DAY FROM l_dt) * 86400000 + EXTRACT(HOUR FROM l_dt) * 3600000
          + EXTRACT(MINUTE FROM l_dt) * 60000 + EXTRACT(SECOND FROM l_dt) * 1000;
  IF v_r IS NOT NULL AND l_blob IS NULL THEN
    DBMS_LOB.CREATETEMPORARY(l_blob, TRUE);
    IF DBMS_LOB.GETLENGTH(v_r) > 0 THEN
      DBMS_LOB.COPY(l_blob, v_r, DBMS_LOB.GETLENGTH(v_r));
    END IF;
  END IF;
  aus('RETURN', 'BLOB', a_lob(v_r));
  BEGIN IF DBMS_LOB.ISTEMPORARY(l_tmp) = 1 THEN DBMS_LOB.FREETEMPORARY(l_tmp); END IF; EXCEPTION WHEN OTHERS THEN NULL; END;
  BEGIN IF DBMS_LOB.ISTEMPORARY(l_tmpc) = 1 THEN DBMS_LOB.FREETEMPORARY(l_tmpc); END IF; EXCEPTION WHEN OTHERS THEN NULL; END;
  DBMS_OUTPUT.PUT_LINE('Dauer: ' || ROUND(l_ms, 1) || ' ms');
  IF l_code IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('wirft ' || l_text); END IF;
  IF l_vor IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('vorher:' || CHR(10) || l_vor); END IF;
  IF l_nach IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('nachher:' || CHR(10) || l_nach); END IF;
END;
/
ROLLBACK;

-- 20:58:01 · A01 · analysieren(p_quelle IN ORDSource, p_optionen IN VARCHAR2) → VARCHAR2
-- ORD_Studio · ORDX-Labor · ORDX ordx.ordx_format.analysieren · A01
-- läuft auf einer Kopie des Objekts; danach ROLLBACK
SET SERVEROUTPUT ON SIZE UNLIMITED
DECLARE
  o_med   ORDSYS.ORDAudio;
  l_tmp   BLOB;
  l_tmpc  CLOB;
  l_t0    TIMESTAMP WITH TIME ZONE;
  l_dt    INTERVAL DAY(3) TO SECOND(6);
  l_code  NUMBER;
  l_text  VARCHAR2(32767);
  l_ms    NUMBER;
  l_vor   VARCHAR2(32767);
  l_nach  VARCHAR2(32767);
  l_aus   CLOB;
  l_blob  BLOB;
  l_clob  CLOB;
  v_p_quelle ORDSYS.ORDSOURCE;
  v_p_optionen VARCHAR2(32767);
  v_r     VARCHAR2(32767);
  FUNCTION a_lob(l BLOB) RETURN VARCHAR2 IS
  BEGIN
    IF l IS NULL THEN RETURN 'NULL'; END IF;
    RETURN DBMS_LOB.GETLENGTH(l) || ' Byte';
  END;
  FUNCTION a_clob(l CLOB) RETURN VARCHAR2 IS
  BEGIN
    IF l IS NULL THEN RETURN 'NULL'; END IF;
    RETURN DBMS_LOB.GETLENGTH(l) || ' Zeichen';
  END;
  FUNCTION a_bfile(f BFILE) RETURN VARCHAR2 IS
    l_d VARCHAR2(128);
    l_n VARCHAR2(4000);
  BEGIN
    IF f IS NULL THEN RETURN NULL; END IF;
    DBMS_LOB.FILEGETNAME(f, l_d, l_n);
    RETURN l_d || '/' || l_n;
  END;
  FUNCTION a_q(q ORDSYS.ORDSource) RETURN VARCHAR2 IS
  BEGIN
    IF q IS NULL THEN RETURN 'source=NULL'; END IF;
    RETURN 'source.srcType=' || q.srcType || CHR(10) || 'source.srcLocation=' || q.srcLocation
        || CHR(10) || 'source.srcName=' || q.srcName || CHR(10) || 'source.local=' || q.local
        || CHR(10) || 'source.updateTime=' || TO_CHAR(q.updateTime, 'YYYY-MM-DD HH24:MI:SS')
        || CHR(10) || 'source.localData=' || a_lob(q.localData);
  END;
  FUNCTION a_img(o ORDSYS.ORDImage) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'height=' || o.height || CHR(10) || 'width=' || o.width || CHR(10) || 'contentLength='
        || o.contentLength || CHR(10) || 'fileFormat=' || o.fileFormat || CHR(10) || 'contentFormat='
        || o.contentFormat || CHR(10) || 'compressionFormat=' || o.compressionFormat || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_aud(o ORDSYS.ORDAudio) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'description=' || o.description || CHR(10) || 'format=' || o.format || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || 'encoding=' || o.encoding || CHR(10)
        || 'numberOfChannels=' || o.numberOfChannels || CHR(10) || 'samplingRate=' || o.samplingRate
        || CHR(10) || 'sampleSize=' || o.sampleSize || CHR(10) || 'compressionType='
        || o.compressionType || CHR(10) || 'audioDuration=' || o.audioDuration || CHR(10)
        || 'comments=' || a_clob(o.comments) || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_vid(o ORDSYS.ORDVideo) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'description=' || o.description || CHR(10) || 'format=' || o.format || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || 'width=' || o.width || CHR(10) || 'height='
        || o.height || CHR(10) || 'frameResolution=' || o.frameResolution || CHR(10) || 'frameRate='
        || o.frameRate || CHR(10) || 'videoDuration=' || o.videoDuration || CHR(10)
        || 'numberOfFrames=' || o.numberOfFrames || CHR(10) || 'compressionType=' || o.compressionType
        || CHR(10) || 'numberOfColors=' || o.numberOfColors || CHR(10) || 'bitRate=' || o.bitRate
        || CHR(10) || 'comments=' || a_clob(o.comments) || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_doc(o ORDSYS.ORDDoc) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'format=' || o.format || CHR(10) || 'mimeType=' || o.mimeType || CHR(10)
        || 'contentLength=' || o.contentLength || CHR(10) || 'comments=' || a_clob(o.comments)
        || CHR(10) || a_q(o.source);
  END;
  PROCEDURE aus(n VARCHAR2, t VARCHAR2, w VARCHAR2) IS
  BEGIN
    DBMS_OUTPUT.PUT_LINE(n || ' (' || t || '): ' || NVL(w, 'NULL'));
  END;
BEGIN
  SELECT t.audio INTO o_med FROM ka_audio t WHERE t.medium_id = 1042;
  -- die Kopie: Inhalt und comments in temporaere LOBs, die Tabelle bleibt unberuehrt
  IF o_med.source IS NOT NULL AND o_med.source.localData IS NOT NULL THEN
    DBMS_LOB.CREATETEMPORARY(l_tmp, TRUE);
    IF DBMS_LOB.GETLENGTH(o_med.source.localData) > 0 THEN
      DBMS_LOB.COPY(l_tmp, o_med.source.localData, DBMS_LOB.GETLENGTH(o_med.source.localData));
    END IF;
    o_med.source.localData := l_tmp;
  END IF;
  IF o_med.comments IS NOT NULL THEN
    DBMS_LOB.CREATETEMPORARY(l_tmpc, TRUE);
    IF DBMS_LOB.GETLENGTH(o_med.comments) > 0 THEN
      DBMS_LOB.COPY(l_tmpc, o_med.comments, DBMS_LOB.GETLENGTH(o_med.comments));
    END IF;
    o_med.comments := l_tmpc;
  END IF;
  v_p_quelle := o_med.source;
  v_p_optionen := 'tiefe=struktur';
  l_vor := a_q(v_p_quelle);
  l_t0 := SYSTIMESTAMP;
  BEGIN
    v_r := ordx.ordx_format.analysieren(p_quelle => v_p_quelle, p_optionen => v_p_optionen);
  EXCEPTION
    WHEN OTHERS THEN
      l_code := SQLCODE;
      l_text := SQLERRM || CHR(10) || DBMS_UTILITY.FORMAT_ERROR_BACKTRACE;
  END;
  l_dt := SYSTIMESTAMP - l_t0;
  l_ms := EXTRACT(DAY FROM l_dt) * 86400000 + EXTRACT(HOUR FROM l_dt) * 3600000
          + EXTRACT(MINUTE FROM l_dt) * 60000 + EXTRACT(SECOND FROM l_dt) * 1000;
  l_nach := a_q(v_p_quelle);
  aus('RETURN', 'VARCHAR2', v_r);
  BEGIN IF DBMS_LOB.ISTEMPORARY(l_tmp) = 1 THEN DBMS_LOB.FREETEMPORARY(l_tmp); END IF; EXCEPTION WHEN OTHERS THEN NULL; END;
  BEGIN IF DBMS_LOB.ISTEMPORARY(l_tmpc) = 1 THEN DBMS_LOB.FREETEMPORARY(l_tmpc); END IF; EXCEPTION WHEN OTHERS THEN NULL; END;
  DBMS_OUTPUT.PUT_LINE('Dauer: ' || ROUND(l_ms, 1) || ' ms');
  IF l_code IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('wirft ' || l_text); END IF;
  IF l_vor IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('vorher:' || CHR(10) || l_vor); END IF;
  IF l_nach IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('nachher:' || CHR(10) || l_nach); END IF;
END;
/
ROLLBACK;

-- 20:58:01 · A01 · get_sampling_rate(p_audio IN ORDAudio) → NUMBER
-- ORD_Studio · ORDX-Labor · ORDSYS ORDSYS.ORDAudio.getSamplingRate · A01
-- läuft auf einer Kopie des Objekts; danach ROLLBACK
SET SERVEROUTPUT ON SIZE UNLIMITED
DECLARE
  o_med   ORDSYS.ORDAudio;
  l_tmp   BLOB;
  l_tmpc  CLOB;
  l_t0    TIMESTAMP WITH TIME ZONE;
  l_dt    INTERVAL DAY(3) TO SECOND(6);
  l_code  NUMBER;
  l_text  VARCHAR2(32767);
  l_ms    NUMBER;
  l_vor   VARCHAR2(32767);
  l_nach  VARCHAR2(32767);
  l_aus   CLOB;
  l_blob  BLOB;
  l_clob  CLOB;
  v_self  ORDSYS.ORDAUDIO;
  v_r     NUMBER;
  FUNCTION a_lob(l BLOB) RETURN VARCHAR2 IS
  BEGIN
    IF l IS NULL THEN RETURN 'NULL'; END IF;
    RETURN DBMS_LOB.GETLENGTH(l) || ' Byte';
  END;
  FUNCTION a_clob(l CLOB) RETURN VARCHAR2 IS
  BEGIN
    IF l IS NULL THEN RETURN 'NULL'; END IF;
    RETURN DBMS_LOB.GETLENGTH(l) || ' Zeichen';
  END;
  FUNCTION a_bfile(f BFILE) RETURN VARCHAR2 IS
    l_d VARCHAR2(128);
    l_n VARCHAR2(4000);
  BEGIN
    IF f IS NULL THEN RETURN NULL; END IF;
    DBMS_LOB.FILEGETNAME(f, l_d, l_n);
    RETURN l_d || '/' || l_n;
  END;
  FUNCTION a_q(q ORDSYS.ORDSource) RETURN VARCHAR2 IS
  BEGIN
    IF q IS NULL THEN RETURN 'source=NULL'; END IF;
    RETURN 'source.srcType=' || q.srcType || CHR(10) || 'source.srcLocation=' || q.srcLocation
        || CHR(10) || 'source.srcName=' || q.srcName || CHR(10) || 'source.local=' || q.local
        || CHR(10) || 'source.updateTime=' || TO_CHAR(q.updateTime, 'YYYY-MM-DD HH24:MI:SS')
        || CHR(10) || 'source.localData=' || a_lob(q.localData);
  END;
  FUNCTION a_img(o ORDSYS.ORDImage) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'height=' || o.height || CHR(10) || 'width=' || o.width || CHR(10) || 'contentLength='
        || o.contentLength || CHR(10) || 'fileFormat=' || o.fileFormat || CHR(10) || 'contentFormat='
        || o.contentFormat || CHR(10) || 'compressionFormat=' || o.compressionFormat || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_aud(o ORDSYS.ORDAudio) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'description=' || o.description || CHR(10) || 'format=' || o.format || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || 'encoding=' || o.encoding || CHR(10)
        || 'numberOfChannels=' || o.numberOfChannels || CHR(10) || 'samplingRate=' || o.samplingRate
        || CHR(10) || 'sampleSize=' || o.sampleSize || CHR(10) || 'compressionType='
        || o.compressionType || CHR(10) || 'audioDuration=' || o.audioDuration || CHR(10)
        || 'comments=' || a_clob(o.comments) || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_vid(o ORDSYS.ORDVideo) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'description=' || o.description || CHR(10) || 'format=' || o.format || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || 'width=' || o.width || CHR(10) || 'height='
        || o.height || CHR(10) || 'frameResolution=' || o.frameResolution || CHR(10) || 'frameRate='
        || o.frameRate || CHR(10) || 'videoDuration=' || o.videoDuration || CHR(10)
        || 'numberOfFrames=' || o.numberOfFrames || CHR(10) || 'compressionType=' || o.compressionType
        || CHR(10) || 'numberOfColors=' || o.numberOfColors || CHR(10) || 'bitRate=' || o.bitRate
        || CHR(10) || 'comments=' || a_clob(o.comments) || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_doc(o ORDSYS.ORDDoc) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'format=' || o.format || CHR(10) || 'mimeType=' || o.mimeType || CHR(10)
        || 'contentLength=' || o.contentLength || CHR(10) || 'comments=' || a_clob(o.comments)
        || CHR(10) || a_q(o.source);
  END;
  PROCEDURE aus(n VARCHAR2, t VARCHAR2, w VARCHAR2) IS
  BEGIN
    DBMS_OUTPUT.PUT_LINE(n || ' (' || t || '): ' || NVL(w, 'NULL'));
  END;
BEGIN
  SELECT t.audio INTO o_med FROM ka_audio t WHERE t.medium_id = 1042;
  -- die Kopie: Inhalt und comments in temporaere LOBs, die Tabelle bleibt unberuehrt
  IF o_med.source IS NOT NULL AND o_med.source.localData IS NOT NULL THEN
    DBMS_LOB.CREATETEMPORARY(l_tmp, TRUE);
    IF DBMS_LOB.GETLENGTH(o_med.source.localData) > 0 THEN
      DBMS_LOB.COPY(l_tmp, o_med.source.localData, DBMS_LOB.GETLENGTH(o_med.source.localData));
    END IF;
    o_med.source.localData := l_tmp;
  END IF;
  IF o_med.comments IS NOT NULL THEN
    DBMS_LOB.CREATETEMPORARY(l_tmpc, TRUE);
    IF DBMS_LOB.GETLENGTH(o_med.comments) > 0 THEN
      DBMS_LOB.COPY(l_tmpc, o_med.comments, DBMS_LOB.GETLENGTH(o_med.comments));
    END IF;
    o_med.comments := l_tmpc;
  END IF;
  v_self := o_med;
  l_vor := a_aud(v_self);
  l_t0 := SYSTIMESTAMP;
  BEGIN
    v_r := v_self.getSamplingRate();
  EXCEPTION
    WHEN OTHERS THEN
      l_code := SQLCODE;
      l_text := SQLERRM || CHR(10) || DBMS_UTILITY.FORMAT_ERROR_BACKTRACE;
  END;
  l_dt := SYSTIMESTAMP - l_t0;
  l_ms := EXTRACT(DAY FROM l_dt) * 86400000 + EXTRACT(HOUR FROM l_dt) * 3600000
          + EXTRACT(MINUTE FROM l_dt) * 60000 + EXTRACT(SECOND FROM l_dt) * 1000;
  l_nach := a_aud(v_self);
  aus('RETURN', 'NUMBER', TO_CHAR(v_r, 'TM9', 'NLS_NUMERIC_CHARACTERS=''.,'''));
  BEGIN IF DBMS_LOB.ISTEMPORARY(l_tmp) = 1 THEN DBMS_LOB.FREETEMPORARY(l_tmp); END IF; EXCEPTION WHEN OTHERS THEN NULL; END;
  BEGIN IF DBMS_LOB.ISTEMPORARY(l_tmpc) = 1 THEN DBMS_LOB.FREETEMPORARY(l_tmpc); END IF; EXCEPTION WHEN OTHERS THEN NULL; END;
  DBMS_OUTPUT.PUT_LINE('Dauer: ' || ROUND(l_ms, 1) || ' ms');
  IF l_code IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('wirft ' || l_text); END IF;
  IF l_vor IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('vorher:' || CHR(10) || l_vor); END IF;
  IF l_nach IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('nachher:' || CHR(10) || l_nach); END IF;
END;
/
ROLLBACK;

-- ORD_Studio · ORDX-Labor · ORDX ordx.ordx_audio.get_sampling_rate · A01
-- läuft auf einer Kopie des Objekts; danach ROLLBACK
SET SERVEROUTPUT ON SIZE UNLIMITED
DECLARE
  o_med   ORDSYS.ORDAudio;
  l_tmp   BLOB;
  l_tmpc  CLOB;
  l_t0    TIMESTAMP WITH TIME ZONE;
  l_dt    INTERVAL DAY(3) TO SECOND(6);
  l_code  NUMBER;
  l_text  VARCHAR2(32767);
  l_ms    NUMBER;
  l_vor   VARCHAR2(32767);
  l_nach  VARCHAR2(32767);
  l_aus   CLOB;
  l_blob  BLOB;
  l_clob  CLOB;
  v_p_audio ORDSYS.ORDAUDIO;
  v_r     NUMBER;
  FUNCTION a_lob(l BLOB) RETURN VARCHAR2 IS
  BEGIN
    IF l IS NULL THEN RETURN 'NULL'; END IF;
    RETURN DBMS_LOB.GETLENGTH(l) || ' Byte';
  END;
  FUNCTION a_clob(l CLOB) RETURN VARCHAR2 IS
  BEGIN
    IF l IS NULL THEN RETURN 'NULL'; END IF;
    RETURN DBMS_LOB.GETLENGTH(l) || ' Zeichen';
  END;
  FUNCTION a_bfile(f BFILE) RETURN VARCHAR2 IS
    l_d VARCHAR2(128);
    l_n VARCHAR2(4000);
  BEGIN
    IF f IS NULL THEN RETURN NULL; END IF;
    DBMS_LOB.FILEGETNAME(f, l_d, l_n);
    RETURN l_d || '/' || l_n;
  END;
  FUNCTION a_q(q ORDSYS.ORDSource) RETURN VARCHAR2 IS
  BEGIN
    IF q IS NULL THEN RETURN 'source=NULL'; END IF;
    RETURN 'source.srcType=' || q.srcType || CHR(10) || 'source.srcLocation=' || q.srcLocation
        || CHR(10) || 'source.srcName=' || q.srcName || CHR(10) || 'source.local=' || q.local
        || CHR(10) || 'source.updateTime=' || TO_CHAR(q.updateTime, 'YYYY-MM-DD HH24:MI:SS')
        || CHR(10) || 'source.localData=' || a_lob(q.localData);
  END;
  FUNCTION a_img(o ORDSYS.ORDImage) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'height=' || o.height || CHR(10) || 'width=' || o.width || CHR(10) || 'contentLength='
        || o.contentLength || CHR(10) || 'fileFormat=' || o.fileFormat || CHR(10) || 'contentFormat='
        || o.contentFormat || CHR(10) || 'compressionFormat=' || o.compressionFormat || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_aud(o ORDSYS.ORDAudio) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'description=' || o.description || CHR(10) || 'format=' || o.format || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || 'encoding=' || o.encoding || CHR(10)
        || 'numberOfChannels=' || o.numberOfChannels || CHR(10) || 'samplingRate=' || o.samplingRate
        || CHR(10) || 'sampleSize=' || o.sampleSize || CHR(10) || 'compressionType='
        || o.compressionType || CHR(10) || 'audioDuration=' || o.audioDuration || CHR(10)
        || 'comments=' || a_clob(o.comments) || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_vid(o ORDSYS.ORDVideo) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'description=' || o.description || CHR(10) || 'format=' || o.format || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || 'width=' || o.width || CHR(10) || 'height='
        || o.height || CHR(10) || 'frameResolution=' || o.frameResolution || CHR(10) || 'frameRate='
        || o.frameRate || CHR(10) || 'videoDuration=' || o.videoDuration || CHR(10)
        || 'numberOfFrames=' || o.numberOfFrames || CHR(10) || 'compressionType=' || o.compressionType
        || CHR(10) || 'numberOfColors=' || o.numberOfColors || CHR(10) || 'bitRate=' || o.bitRate
        || CHR(10) || 'comments=' || a_clob(o.comments) || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_doc(o ORDSYS.ORDDoc) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'format=' || o.format || CHR(10) || 'mimeType=' || o.mimeType || CHR(10)
        || 'contentLength=' || o.contentLength || CHR(10) || 'comments=' || a_clob(o.comments)
        || CHR(10) || a_q(o.source);
  END;
  PROCEDURE aus(n VARCHAR2, t VARCHAR2, w VARCHAR2) IS
  BEGIN
    DBMS_OUTPUT.PUT_LINE(n || ' (' || t || '): ' || NVL(w, 'NULL'));
  END;
BEGIN
  SELECT t.audio INTO o_med FROM ka_audio t WHERE t.medium_id = 1042;
  -- die Kopie: Inhalt und comments in temporaere LOBs, die Tabelle bleibt unberuehrt
  IF o_med.source IS NOT NULL AND o_med.source.localData IS NOT NULL THEN
    DBMS_LOB.CREATETEMPORARY(l_tmp, TRUE);
    IF DBMS_LOB.GETLENGTH(o_med.source.localData) > 0 THEN
      DBMS_LOB.COPY(l_tmp, o_med.source.localData, DBMS_LOB.GETLENGTH(o_med.source.localData));
    END IF;
    o_med.source.localData := l_tmp;
  END IF;
  IF o_med.comments IS NOT NULL THEN
    DBMS_LOB.CREATETEMPORARY(l_tmpc, TRUE);
    IF DBMS_LOB.GETLENGTH(o_med.comments) > 0 THEN
      DBMS_LOB.COPY(l_tmpc, o_med.comments, DBMS_LOB.GETLENGTH(o_med.comments));
    END IF;
    o_med.comments := l_tmpc;
  END IF;
  v_p_audio := o_med;
  l_vor := a_aud(v_p_audio);
  l_t0 := SYSTIMESTAMP;
  BEGIN
    v_r := ordx.ordx_audio.get_sampling_rate(p_audio => v_p_audio);
  EXCEPTION
    WHEN OTHERS THEN
      l_code := SQLCODE;
      l_text := SQLERRM || CHR(10) || DBMS_UTILITY.FORMAT_ERROR_BACKTRACE;
  END;
  l_dt := SYSTIMESTAMP - l_t0;
  l_ms := EXTRACT(DAY FROM l_dt) * 86400000 + EXTRACT(HOUR FROM l_dt) * 3600000
          + EXTRACT(MINUTE FROM l_dt) * 60000 + EXTRACT(SECOND FROM l_dt) * 1000;
  l_nach := a_aud(v_p_audio);
  aus('RETURN', 'NUMBER', TO_CHAR(v_r, 'TM9', 'NLS_NUMERIC_CHARACTERS=''.,'''));
  BEGIN IF DBMS_LOB.ISTEMPORARY(l_tmp) = 1 THEN DBMS_LOB.FREETEMPORARY(l_tmp); END IF; EXCEPTION WHEN OTHERS THEN NULL; END;
  BEGIN IF DBMS_LOB.ISTEMPORARY(l_tmpc) = 1 THEN DBMS_LOB.FREETEMPORARY(l_tmpc); END IF; EXCEPTION WHEN OTHERS THEN NULL; END;
  DBMS_OUTPUT.PUT_LINE('Dauer: ' || ROUND(l_ms, 1) || ' ms');
  IF l_code IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('wirft ' || l_text); END IF;
  IF l_vor IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('vorher:' || CHR(10) || l_vor); END IF;
  IF l_nach IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('nachher:' || CHR(10) || l_nach); END IF;
END;
/
ROLLBACK;

-- 20:58:01 · V01 · analysieren(p_quelle IN ORDSource, p_optionen IN VARCHAR2) → VARCHAR2
-- ORD_Studio · ORDX-Labor · ORDX ordx.ordx_format.analysieren · V01
-- läuft auf einer Kopie des Objekts; danach ROLLBACK
SET SERVEROUTPUT ON SIZE UNLIMITED
DECLARE
  o_med   ORDSYS.ORDVideo;
  l_tmp   BLOB;
  l_tmpc  CLOB;
  l_t0    TIMESTAMP WITH TIME ZONE;
  l_dt    INTERVAL DAY(3) TO SECOND(6);
  l_code  NUMBER;
  l_text  VARCHAR2(32767);
  l_ms    NUMBER;
  l_vor   VARCHAR2(32767);
  l_nach  VARCHAR2(32767);
  l_aus   CLOB;
  l_blob  BLOB;
  l_clob  CLOB;
  v_p_quelle ORDSYS.ORDSOURCE;
  v_p_optionen VARCHAR2(32767);
  v_r     VARCHAR2(32767);
  FUNCTION a_lob(l BLOB) RETURN VARCHAR2 IS
  BEGIN
    IF l IS NULL THEN RETURN 'NULL'; END IF;
    RETURN DBMS_LOB.GETLENGTH(l) || ' Byte';
  END;
  FUNCTION a_clob(l CLOB) RETURN VARCHAR2 IS
  BEGIN
    IF l IS NULL THEN RETURN 'NULL'; END IF;
    RETURN DBMS_LOB.GETLENGTH(l) || ' Zeichen';
  END;
  FUNCTION a_bfile(f BFILE) RETURN VARCHAR2 IS
    l_d VARCHAR2(128);
    l_n VARCHAR2(4000);
  BEGIN
    IF f IS NULL THEN RETURN NULL; END IF;
    DBMS_LOB.FILEGETNAME(f, l_d, l_n);
    RETURN l_d || '/' || l_n;
  END;
  FUNCTION a_q(q ORDSYS.ORDSource) RETURN VARCHAR2 IS
  BEGIN
    IF q IS NULL THEN RETURN 'source=NULL'; END IF;
    RETURN 'source.srcType=' || q.srcType || CHR(10) || 'source.srcLocation=' || q.srcLocation
        || CHR(10) || 'source.srcName=' || q.srcName || CHR(10) || 'source.local=' || q.local
        || CHR(10) || 'source.updateTime=' || TO_CHAR(q.updateTime, 'YYYY-MM-DD HH24:MI:SS')
        || CHR(10) || 'source.localData=' || a_lob(q.localData);
  END;
  FUNCTION a_img(o ORDSYS.ORDImage) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'height=' || o.height || CHR(10) || 'width=' || o.width || CHR(10) || 'contentLength='
        || o.contentLength || CHR(10) || 'fileFormat=' || o.fileFormat || CHR(10) || 'contentFormat='
        || o.contentFormat || CHR(10) || 'compressionFormat=' || o.compressionFormat || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_aud(o ORDSYS.ORDAudio) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'description=' || o.description || CHR(10) || 'format=' || o.format || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || 'encoding=' || o.encoding || CHR(10)
        || 'numberOfChannels=' || o.numberOfChannels || CHR(10) || 'samplingRate=' || o.samplingRate
        || CHR(10) || 'sampleSize=' || o.sampleSize || CHR(10) || 'compressionType='
        || o.compressionType || CHR(10) || 'audioDuration=' || o.audioDuration || CHR(10)
        || 'comments=' || a_clob(o.comments) || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_vid(o ORDSYS.ORDVideo) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'description=' || o.description || CHR(10) || 'format=' || o.format || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || 'width=' || o.width || CHR(10) || 'height='
        || o.height || CHR(10) || 'frameResolution=' || o.frameResolution || CHR(10) || 'frameRate='
        || o.frameRate || CHR(10) || 'videoDuration=' || o.videoDuration || CHR(10)
        || 'numberOfFrames=' || o.numberOfFrames || CHR(10) || 'compressionType=' || o.compressionType
        || CHR(10) || 'numberOfColors=' || o.numberOfColors || CHR(10) || 'bitRate=' || o.bitRate
        || CHR(10) || 'comments=' || a_clob(o.comments) || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_doc(o ORDSYS.ORDDoc) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'format=' || o.format || CHR(10) || 'mimeType=' || o.mimeType || CHR(10)
        || 'contentLength=' || o.contentLength || CHR(10) || 'comments=' || a_clob(o.comments)
        || CHR(10) || a_q(o.source);
  END;
  PROCEDURE aus(n VARCHAR2, t VARCHAR2, w VARCHAR2) IS
  BEGIN
    DBMS_OUTPUT.PUT_LINE(n || ' (' || t || '): ' || NVL(w, 'NULL'));
  END;
BEGIN
  SELECT t.video INTO o_med FROM ka_video t WHERE t.medium_id = 1057;
  -- die Kopie: Inhalt und comments in temporaere LOBs, die Tabelle bleibt unberuehrt
  IF o_med.source IS NOT NULL AND o_med.source.localData IS NOT NULL THEN
    DBMS_LOB.CREATETEMPORARY(l_tmp, TRUE);
    IF DBMS_LOB.GETLENGTH(o_med.source.localData) > 0 THEN
      DBMS_LOB.COPY(l_tmp, o_med.source.localData, DBMS_LOB.GETLENGTH(o_med.source.localData));
    END IF;
    o_med.source.localData := l_tmp;
  END IF;
  IF o_med.comments IS NOT NULL THEN
    DBMS_LOB.CREATETEMPORARY(l_tmpc, TRUE);
    IF DBMS_LOB.GETLENGTH(o_med.comments) > 0 THEN
      DBMS_LOB.COPY(l_tmpc, o_med.comments, DBMS_LOB.GETLENGTH(o_med.comments));
    END IF;
    o_med.comments := l_tmpc;
  END IF;
  v_p_quelle := o_med.source;
  v_p_optionen := 'tiefe=struktur';
  l_vor := a_q(v_p_quelle);
  l_t0 := SYSTIMESTAMP;
  BEGIN
    v_r := ordx.ordx_format.analysieren(p_quelle => v_p_quelle, p_optionen => v_p_optionen);
  EXCEPTION
    WHEN OTHERS THEN
      l_code := SQLCODE;
      l_text := SQLERRM || CHR(10) || DBMS_UTILITY.FORMAT_ERROR_BACKTRACE;
  END;
  l_dt := SYSTIMESTAMP - l_t0;
  l_ms := EXTRACT(DAY FROM l_dt) * 86400000 + EXTRACT(HOUR FROM l_dt) * 3600000
          + EXTRACT(MINUTE FROM l_dt) * 60000 + EXTRACT(SECOND FROM l_dt) * 1000;
  l_nach := a_q(v_p_quelle);
  aus('RETURN', 'VARCHAR2', v_r);
  BEGIN IF DBMS_LOB.ISTEMPORARY(l_tmp) = 1 THEN DBMS_LOB.FREETEMPORARY(l_tmp); END IF; EXCEPTION WHEN OTHERS THEN NULL; END;
  BEGIN IF DBMS_LOB.ISTEMPORARY(l_tmpc) = 1 THEN DBMS_LOB.FREETEMPORARY(l_tmpc); END IF; EXCEPTION WHEN OTHERS THEN NULL; END;
  DBMS_OUTPUT.PUT_LINE('Dauer: ' || ROUND(l_ms, 1) || ' ms');
  IF l_code IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('wirft ' || l_text); END IF;
  IF l_vor IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('vorher:' || CHR(10) || l_vor); END IF;
  IF l_nach IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('nachher:' || CHR(10) || l_nach); END IF;
END;
/
ROLLBACK;

-- 20:58:01 · V01 · get_frame_rate(p_video IN ORDVideo) → NUMBER
-- ORD_Studio · ORDX-Labor · ORDSYS ORDSYS.ORDVideo.getFrameRate · V01
-- läuft auf einer Kopie des Objekts; danach ROLLBACK
SET SERVEROUTPUT ON SIZE UNLIMITED
DECLARE
  o_med   ORDSYS.ORDVideo;
  l_tmp   BLOB;
  l_tmpc  CLOB;
  l_t0    TIMESTAMP WITH TIME ZONE;
  l_dt    INTERVAL DAY(3) TO SECOND(6);
  l_code  NUMBER;
  l_text  VARCHAR2(32767);
  l_ms    NUMBER;
  l_vor   VARCHAR2(32767);
  l_nach  VARCHAR2(32767);
  l_aus   CLOB;
  l_blob  BLOB;
  l_clob  CLOB;
  v_self  ORDSYS.ORDVIDEO;
  v_r     NUMBER;
  FUNCTION a_lob(l BLOB) RETURN VARCHAR2 IS
  BEGIN
    IF l IS NULL THEN RETURN 'NULL'; END IF;
    RETURN DBMS_LOB.GETLENGTH(l) || ' Byte';
  END;
  FUNCTION a_clob(l CLOB) RETURN VARCHAR2 IS
  BEGIN
    IF l IS NULL THEN RETURN 'NULL'; END IF;
    RETURN DBMS_LOB.GETLENGTH(l) || ' Zeichen';
  END;
  FUNCTION a_bfile(f BFILE) RETURN VARCHAR2 IS
    l_d VARCHAR2(128);
    l_n VARCHAR2(4000);
  BEGIN
    IF f IS NULL THEN RETURN NULL; END IF;
    DBMS_LOB.FILEGETNAME(f, l_d, l_n);
    RETURN l_d || '/' || l_n;
  END;
  FUNCTION a_q(q ORDSYS.ORDSource) RETURN VARCHAR2 IS
  BEGIN
    IF q IS NULL THEN RETURN 'source=NULL'; END IF;
    RETURN 'source.srcType=' || q.srcType || CHR(10) || 'source.srcLocation=' || q.srcLocation
        || CHR(10) || 'source.srcName=' || q.srcName || CHR(10) || 'source.local=' || q.local
        || CHR(10) || 'source.updateTime=' || TO_CHAR(q.updateTime, 'YYYY-MM-DD HH24:MI:SS')
        || CHR(10) || 'source.localData=' || a_lob(q.localData);
  END;
  FUNCTION a_img(o ORDSYS.ORDImage) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'height=' || o.height || CHR(10) || 'width=' || o.width || CHR(10) || 'contentLength='
        || o.contentLength || CHR(10) || 'fileFormat=' || o.fileFormat || CHR(10) || 'contentFormat='
        || o.contentFormat || CHR(10) || 'compressionFormat=' || o.compressionFormat || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_aud(o ORDSYS.ORDAudio) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'description=' || o.description || CHR(10) || 'format=' || o.format || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || 'encoding=' || o.encoding || CHR(10)
        || 'numberOfChannels=' || o.numberOfChannels || CHR(10) || 'samplingRate=' || o.samplingRate
        || CHR(10) || 'sampleSize=' || o.sampleSize || CHR(10) || 'compressionType='
        || o.compressionType || CHR(10) || 'audioDuration=' || o.audioDuration || CHR(10)
        || 'comments=' || a_clob(o.comments) || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_vid(o ORDSYS.ORDVideo) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'description=' || o.description || CHR(10) || 'format=' || o.format || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || 'width=' || o.width || CHR(10) || 'height='
        || o.height || CHR(10) || 'frameResolution=' || o.frameResolution || CHR(10) || 'frameRate='
        || o.frameRate || CHR(10) || 'videoDuration=' || o.videoDuration || CHR(10)
        || 'numberOfFrames=' || o.numberOfFrames || CHR(10) || 'compressionType=' || o.compressionType
        || CHR(10) || 'numberOfColors=' || o.numberOfColors || CHR(10) || 'bitRate=' || o.bitRate
        || CHR(10) || 'comments=' || a_clob(o.comments) || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_doc(o ORDSYS.ORDDoc) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'format=' || o.format || CHR(10) || 'mimeType=' || o.mimeType || CHR(10)
        || 'contentLength=' || o.contentLength || CHR(10) || 'comments=' || a_clob(o.comments)
        || CHR(10) || a_q(o.source);
  END;
  PROCEDURE aus(n VARCHAR2, t VARCHAR2, w VARCHAR2) IS
  BEGIN
    DBMS_OUTPUT.PUT_LINE(n || ' (' || t || '): ' || NVL(w, 'NULL'));
  END;
BEGIN
  SELECT t.video INTO o_med FROM ka_video t WHERE t.medium_id = 1057;
  -- die Kopie: Inhalt und comments in temporaere LOBs, die Tabelle bleibt unberuehrt
  IF o_med.source IS NOT NULL AND o_med.source.localData IS NOT NULL THEN
    DBMS_LOB.CREATETEMPORARY(l_tmp, TRUE);
    IF DBMS_LOB.GETLENGTH(o_med.source.localData) > 0 THEN
      DBMS_LOB.COPY(l_tmp, o_med.source.localData, DBMS_LOB.GETLENGTH(o_med.source.localData));
    END IF;
    o_med.source.localData := l_tmp;
  END IF;
  IF o_med.comments IS NOT NULL THEN
    DBMS_LOB.CREATETEMPORARY(l_tmpc, TRUE);
    IF DBMS_LOB.GETLENGTH(o_med.comments) > 0 THEN
      DBMS_LOB.COPY(l_tmpc, o_med.comments, DBMS_LOB.GETLENGTH(o_med.comments));
    END IF;
    o_med.comments := l_tmpc;
  END IF;
  v_self := o_med;
  l_vor := a_vid(v_self);
  l_t0 := SYSTIMESTAMP;
  BEGIN
    v_r := v_self.getFrameRate();
  EXCEPTION
    WHEN OTHERS THEN
      l_code := SQLCODE;
      l_text := SQLERRM || CHR(10) || DBMS_UTILITY.FORMAT_ERROR_BACKTRACE;
  END;
  l_dt := SYSTIMESTAMP - l_t0;
  l_ms := EXTRACT(DAY FROM l_dt) * 86400000 + EXTRACT(HOUR FROM l_dt) * 3600000
          + EXTRACT(MINUTE FROM l_dt) * 60000 + EXTRACT(SECOND FROM l_dt) * 1000;
  l_nach := a_vid(v_self);
  aus('RETURN', 'NUMBER', TO_CHAR(v_r, 'TM9', 'NLS_NUMERIC_CHARACTERS=''.,'''));
  BEGIN IF DBMS_LOB.ISTEMPORARY(l_tmp) = 1 THEN DBMS_LOB.FREETEMPORARY(l_tmp); END IF; EXCEPTION WHEN OTHERS THEN NULL; END;
  BEGIN IF DBMS_LOB.ISTEMPORARY(l_tmpc) = 1 THEN DBMS_LOB.FREETEMPORARY(l_tmpc); END IF; EXCEPTION WHEN OTHERS THEN NULL; END;
  DBMS_OUTPUT.PUT_LINE('Dauer: ' || ROUND(l_ms, 1) || ' ms');
  IF l_code IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('wirft ' || l_text); END IF;
  IF l_vor IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('vorher:' || CHR(10) || l_vor); END IF;
  IF l_nach IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('nachher:' || CHR(10) || l_nach); END IF;
END;
/
ROLLBACK;

-- ORD_Studio · ORDX-Labor · ORDX ordx.ordx_video.get_frame_rate · V01
-- läuft auf einer Kopie des Objekts; danach ROLLBACK
SET SERVEROUTPUT ON SIZE UNLIMITED
DECLARE
  o_med   ORDSYS.ORDVideo;
  l_tmp   BLOB;
  l_tmpc  CLOB;
  l_t0    TIMESTAMP WITH TIME ZONE;
  l_dt    INTERVAL DAY(3) TO SECOND(6);
  l_code  NUMBER;
  l_text  VARCHAR2(32767);
  l_ms    NUMBER;
  l_vor   VARCHAR2(32767);
  l_nach  VARCHAR2(32767);
  l_aus   CLOB;
  l_blob  BLOB;
  l_clob  CLOB;
  v_p_video ORDSYS.ORDVIDEO;
  v_r     NUMBER;
  FUNCTION a_lob(l BLOB) RETURN VARCHAR2 IS
  BEGIN
    IF l IS NULL THEN RETURN 'NULL'; END IF;
    RETURN DBMS_LOB.GETLENGTH(l) || ' Byte';
  END;
  FUNCTION a_clob(l CLOB) RETURN VARCHAR2 IS
  BEGIN
    IF l IS NULL THEN RETURN 'NULL'; END IF;
    RETURN DBMS_LOB.GETLENGTH(l) || ' Zeichen';
  END;
  FUNCTION a_bfile(f BFILE) RETURN VARCHAR2 IS
    l_d VARCHAR2(128);
    l_n VARCHAR2(4000);
  BEGIN
    IF f IS NULL THEN RETURN NULL; END IF;
    DBMS_LOB.FILEGETNAME(f, l_d, l_n);
    RETURN l_d || '/' || l_n;
  END;
  FUNCTION a_q(q ORDSYS.ORDSource) RETURN VARCHAR2 IS
  BEGIN
    IF q IS NULL THEN RETURN 'source=NULL'; END IF;
    RETURN 'source.srcType=' || q.srcType || CHR(10) || 'source.srcLocation=' || q.srcLocation
        || CHR(10) || 'source.srcName=' || q.srcName || CHR(10) || 'source.local=' || q.local
        || CHR(10) || 'source.updateTime=' || TO_CHAR(q.updateTime, 'YYYY-MM-DD HH24:MI:SS')
        || CHR(10) || 'source.localData=' || a_lob(q.localData);
  END;
  FUNCTION a_img(o ORDSYS.ORDImage) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'height=' || o.height || CHR(10) || 'width=' || o.width || CHR(10) || 'contentLength='
        || o.contentLength || CHR(10) || 'fileFormat=' || o.fileFormat || CHR(10) || 'contentFormat='
        || o.contentFormat || CHR(10) || 'compressionFormat=' || o.compressionFormat || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_aud(o ORDSYS.ORDAudio) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'description=' || o.description || CHR(10) || 'format=' || o.format || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || 'encoding=' || o.encoding || CHR(10)
        || 'numberOfChannels=' || o.numberOfChannels || CHR(10) || 'samplingRate=' || o.samplingRate
        || CHR(10) || 'sampleSize=' || o.sampleSize || CHR(10) || 'compressionType='
        || o.compressionType || CHR(10) || 'audioDuration=' || o.audioDuration || CHR(10)
        || 'comments=' || a_clob(o.comments) || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_vid(o ORDSYS.ORDVideo) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'description=' || o.description || CHR(10) || 'format=' || o.format || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || 'width=' || o.width || CHR(10) || 'height='
        || o.height || CHR(10) || 'frameResolution=' || o.frameResolution || CHR(10) || 'frameRate='
        || o.frameRate || CHR(10) || 'videoDuration=' || o.videoDuration || CHR(10)
        || 'numberOfFrames=' || o.numberOfFrames || CHR(10) || 'compressionType=' || o.compressionType
        || CHR(10) || 'numberOfColors=' || o.numberOfColors || CHR(10) || 'bitRate=' || o.bitRate
        || CHR(10) || 'comments=' || a_clob(o.comments) || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_doc(o ORDSYS.ORDDoc) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'format=' || o.format || CHR(10) || 'mimeType=' || o.mimeType || CHR(10)
        || 'contentLength=' || o.contentLength || CHR(10) || 'comments=' || a_clob(o.comments)
        || CHR(10) || a_q(o.source);
  END;
  PROCEDURE aus(n VARCHAR2, t VARCHAR2, w VARCHAR2) IS
  BEGIN
    DBMS_OUTPUT.PUT_LINE(n || ' (' || t || '): ' || NVL(w, 'NULL'));
  END;
BEGIN
  SELECT t.video INTO o_med FROM ka_video t WHERE t.medium_id = 1057;
  -- die Kopie: Inhalt und comments in temporaere LOBs, die Tabelle bleibt unberuehrt
  IF o_med.source IS NOT NULL AND o_med.source.localData IS NOT NULL THEN
    DBMS_LOB.CREATETEMPORARY(l_tmp, TRUE);
    IF DBMS_LOB.GETLENGTH(o_med.source.localData) > 0 THEN
      DBMS_LOB.COPY(l_tmp, o_med.source.localData, DBMS_LOB.GETLENGTH(o_med.source.localData));
    END IF;
    o_med.source.localData := l_tmp;
  END IF;
  IF o_med.comments IS NOT NULL THEN
    DBMS_LOB.CREATETEMPORARY(l_tmpc, TRUE);
    IF DBMS_LOB.GETLENGTH(o_med.comments) > 0 THEN
      DBMS_LOB.COPY(l_tmpc, o_med.comments, DBMS_LOB.GETLENGTH(o_med.comments));
    END IF;
    o_med.comments := l_tmpc;
  END IF;
  v_p_video := o_med;
  l_vor := a_vid(v_p_video);
  l_t0 := SYSTIMESTAMP;
  BEGIN
    v_r := ordx.ordx_video.get_frame_rate(p_video => v_p_video);
  EXCEPTION
    WHEN OTHERS THEN
      l_code := SQLCODE;
      l_text := SQLERRM || CHR(10) || DBMS_UTILITY.FORMAT_ERROR_BACKTRACE;
  END;
  l_dt := SYSTIMESTAMP - l_t0;
  l_ms := EXTRACT(DAY FROM l_dt) * 86400000 + EXTRACT(HOUR FROM l_dt) * 3600000
          + EXTRACT(MINUTE FROM l_dt) * 60000 + EXTRACT(SECOND FROM l_dt) * 1000;
  l_nach := a_vid(v_p_video);
  aus('RETURN', 'NUMBER', TO_CHAR(v_r, 'TM9', 'NLS_NUMERIC_CHARACTERS=''.,'''));
  BEGIN IF DBMS_LOB.ISTEMPORARY(l_tmp) = 1 THEN DBMS_LOB.FREETEMPORARY(l_tmp); END IF; EXCEPTION WHEN OTHERS THEN NULL; END;
  BEGIN IF DBMS_LOB.ISTEMPORARY(l_tmpc) = 1 THEN DBMS_LOB.FREETEMPORARY(l_tmpc); END IF; EXCEPTION WHEN OTHERS THEN NULL; END;
  DBMS_OUTPUT.PUT_LINE('Dauer: ' || ROUND(l_ms, 1) || ' ms');
  IF l_code IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('wirft ' || l_text); END IF;
  IF l_vor IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('vorher:' || CHR(10) || l_vor); END IF;
  IF l_nach IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('nachher:' || CHR(10) || l_nach); END IF;
END;
/
ROLLBACK;

-- 20:58:02 · D01 · analysieren(p_quelle IN ORDSource, p_optionen IN VARCHAR2) → VARCHAR2
-- ORD_Studio · ORDX-Labor · ORDX ordx.ordx_format.analysieren · D01
-- läuft auf einer Kopie des Objekts; danach ROLLBACK
SET SERVEROUTPUT ON SIZE UNLIMITED
DECLARE
  o_med   ORDSYS.ORDDoc;
  l_tmp   BLOB;
  l_tmpc  CLOB;
  l_t0    TIMESTAMP WITH TIME ZONE;
  l_dt    INTERVAL DAY(3) TO SECOND(6);
  l_code  NUMBER;
  l_text  VARCHAR2(32767);
  l_ms    NUMBER;
  l_vor   VARCHAR2(32767);
  l_nach  VARCHAR2(32767);
  l_aus   CLOB;
  l_blob  BLOB;
  l_clob  CLOB;
  v_p_quelle ORDSYS.ORDSOURCE;
  v_p_optionen VARCHAR2(32767);
  v_r     VARCHAR2(32767);
  FUNCTION a_lob(l BLOB) RETURN VARCHAR2 IS
  BEGIN
    IF l IS NULL THEN RETURN 'NULL'; END IF;
    RETURN DBMS_LOB.GETLENGTH(l) || ' Byte';
  END;
  FUNCTION a_clob(l CLOB) RETURN VARCHAR2 IS
  BEGIN
    IF l IS NULL THEN RETURN 'NULL'; END IF;
    RETURN DBMS_LOB.GETLENGTH(l) || ' Zeichen';
  END;
  FUNCTION a_bfile(f BFILE) RETURN VARCHAR2 IS
    l_d VARCHAR2(128);
    l_n VARCHAR2(4000);
  BEGIN
    IF f IS NULL THEN RETURN NULL; END IF;
    DBMS_LOB.FILEGETNAME(f, l_d, l_n);
    RETURN l_d || '/' || l_n;
  END;
  FUNCTION a_q(q ORDSYS.ORDSource) RETURN VARCHAR2 IS
  BEGIN
    IF q IS NULL THEN RETURN 'source=NULL'; END IF;
    RETURN 'source.srcType=' || q.srcType || CHR(10) || 'source.srcLocation=' || q.srcLocation
        || CHR(10) || 'source.srcName=' || q.srcName || CHR(10) || 'source.local=' || q.local
        || CHR(10) || 'source.updateTime=' || TO_CHAR(q.updateTime, 'YYYY-MM-DD HH24:MI:SS')
        || CHR(10) || 'source.localData=' || a_lob(q.localData);
  END;
  FUNCTION a_img(o ORDSYS.ORDImage) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'height=' || o.height || CHR(10) || 'width=' || o.width || CHR(10) || 'contentLength='
        || o.contentLength || CHR(10) || 'fileFormat=' || o.fileFormat || CHR(10) || 'contentFormat='
        || o.contentFormat || CHR(10) || 'compressionFormat=' || o.compressionFormat || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_aud(o ORDSYS.ORDAudio) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'description=' || o.description || CHR(10) || 'format=' || o.format || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || 'encoding=' || o.encoding || CHR(10)
        || 'numberOfChannels=' || o.numberOfChannels || CHR(10) || 'samplingRate=' || o.samplingRate
        || CHR(10) || 'sampleSize=' || o.sampleSize || CHR(10) || 'compressionType='
        || o.compressionType || CHR(10) || 'audioDuration=' || o.audioDuration || CHR(10)
        || 'comments=' || a_clob(o.comments) || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_vid(o ORDSYS.ORDVideo) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'description=' || o.description || CHR(10) || 'format=' || o.format || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || 'width=' || o.width || CHR(10) || 'height='
        || o.height || CHR(10) || 'frameResolution=' || o.frameResolution || CHR(10) || 'frameRate='
        || o.frameRate || CHR(10) || 'videoDuration=' || o.videoDuration || CHR(10)
        || 'numberOfFrames=' || o.numberOfFrames || CHR(10) || 'compressionType=' || o.compressionType
        || CHR(10) || 'numberOfColors=' || o.numberOfColors || CHR(10) || 'bitRate=' || o.bitRate
        || CHR(10) || 'comments=' || a_clob(o.comments) || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_doc(o ORDSYS.ORDDoc) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'format=' || o.format || CHR(10) || 'mimeType=' || o.mimeType || CHR(10)
        || 'contentLength=' || o.contentLength || CHR(10) || 'comments=' || a_clob(o.comments)
        || CHR(10) || a_q(o.source);
  END;
  PROCEDURE aus(n VARCHAR2, t VARCHAR2, w VARCHAR2) IS
  BEGIN
    DBMS_OUTPUT.PUT_LINE(n || ' (' || t || '): ' || NVL(w, 'NULL'));
  END;
BEGIN
  SELECT t.dokument INTO o_med FROM ka_dokument t WHERE t.medium_id = 1063;
  -- die Kopie: Inhalt und comments in temporaere LOBs, die Tabelle bleibt unberuehrt
  IF o_med.source IS NOT NULL AND o_med.source.localData IS NOT NULL THEN
    DBMS_LOB.CREATETEMPORARY(l_tmp, TRUE);
    IF DBMS_LOB.GETLENGTH(o_med.source.localData) > 0 THEN
      DBMS_LOB.COPY(l_tmp, o_med.source.localData, DBMS_LOB.GETLENGTH(o_med.source.localData));
    END IF;
    o_med.source.localData := l_tmp;
  END IF;
  IF o_med.comments IS NOT NULL THEN
    DBMS_LOB.CREATETEMPORARY(l_tmpc, TRUE);
    IF DBMS_LOB.GETLENGTH(o_med.comments) > 0 THEN
      DBMS_LOB.COPY(l_tmpc, o_med.comments, DBMS_LOB.GETLENGTH(o_med.comments));
    END IF;
    o_med.comments := l_tmpc;
  END IF;
  v_p_quelle := o_med.source;
  v_p_optionen := 'tiefe=struktur';
  l_vor := a_q(v_p_quelle);
  l_t0 := SYSTIMESTAMP;
  BEGIN
    v_r := ordx.ordx_format.analysieren(p_quelle => v_p_quelle, p_optionen => v_p_optionen);
  EXCEPTION
    WHEN OTHERS THEN
      l_code := SQLCODE;
      l_text := SQLERRM || CHR(10) || DBMS_UTILITY.FORMAT_ERROR_BACKTRACE;
  END;
  l_dt := SYSTIMESTAMP - l_t0;
  l_ms := EXTRACT(DAY FROM l_dt) * 86400000 + EXTRACT(HOUR FROM l_dt) * 3600000
          + EXTRACT(MINUTE FROM l_dt) * 60000 + EXTRACT(SECOND FROM l_dt) * 1000;
  l_nach := a_q(v_p_quelle);
  aus('RETURN', 'VARCHAR2', v_r);
  BEGIN IF DBMS_LOB.ISTEMPORARY(l_tmp) = 1 THEN DBMS_LOB.FREETEMPORARY(l_tmp); END IF; EXCEPTION WHEN OTHERS THEN NULL; END;
  BEGIN IF DBMS_LOB.ISTEMPORARY(l_tmpc) = 1 THEN DBMS_LOB.FREETEMPORARY(l_tmpc); END IF; EXCEPTION WHEN OTHERS THEN NULL; END;
  DBMS_OUTPUT.PUT_LINE('Dauer: ' || ROUND(l_ms, 1) || ' ms');
  IF l_code IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('wirft ' || l_text); END IF;
  IF l_vor IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('vorher:' || CHR(10) || l_vor); END IF;
  IF l_nach IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('nachher:' || CHR(10) || l_nach); END IF;
END;
/
ROLLBACK;

-- 20:58:02 · D01 · get_mime_type(p_doc IN ORDDoc) → VARCHAR2
-- ORD_Studio · ORDX-Labor · ORDSYS ORDSYS.ORDDoc.getMimeType · D01
-- läuft auf einer Kopie des Objekts; danach ROLLBACK
SET SERVEROUTPUT ON SIZE UNLIMITED
DECLARE
  o_med   ORDSYS.ORDDoc;
  l_tmp   BLOB;
  l_tmpc  CLOB;
  l_t0    TIMESTAMP WITH TIME ZONE;
  l_dt    INTERVAL DAY(3) TO SECOND(6);
  l_code  NUMBER;
  l_text  VARCHAR2(32767);
  l_ms    NUMBER;
  l_vor   VARCHAR2(32767);
  l_nach  VARCHAR2(32767);
  l_aus   CLOB;
  l_blob  BLOB;
  l_clob  CLOB;
  v_self  ORDSYS.ORDDOC;
  v_r     VARCHAR2(32767);
  FUNCTION a_lob(l BLOB) RETURN VARCHAR2 IS
  BEGIN
    IF l IS NULL THEN RETURN 'NULL'; END IF;
    RETURN DBMS_LOB.GETLENGTH(l) || ' Byte';
  END;
  FUNCTION a_clob(l CLOB) RETURN VARCHAR2 IS
  BEGIN
    IF l IS NULL THEN RETURN 'NULL'; END IF;
    RETURN DBMS_LOB.GETLENGTH(l) || ' Zeichen';
  END;
  FUNCTION a_bfile(f BFILE) RETURN VARCHAR2 IS
    l_d VARCHAR2(128);
    l_n VARCHAR2(4000);
  BEGIN
    IF f IS NULL THEN RETURN NULL; END IF;
    DBMS_LOB.FILEGETNAME(f, l_d, l_n);
    RETURN l_d || '/' || l_n;
  END;
  FUNCTION a_q(q ORDSYS.ORDSource) RETURN VARCHAR2 IS
  BEGIN
    IF q IS NULL THEN RETURN 'source=NULL'; END IF;
    RETURN 'source.srcType=' || q.srcType || CHR(10) || 'source.srcLocation=' || q.srcLocation
        || CHR(10) || 'source.srcName=' || q.srcName || CHR(10) || 'source.local=' || q.local
        || CHR(10) || 'source.updateTime=' || TO_CHAR(q.updateTime, 'YYYY-MM-DD HH24:MI:SS')
        || CHR(10) || 'source.localData=' || a_lob(q.localData);
  END;
  FUNCTION a_img(o ORDSYS.ORDImage) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'height=' || o.height || CHR(10) || 'width=' || o.width || CHR(10) || 'contentLength='
        || o.contentLength || CHR(10) || 'fileFormat=' || o.fileFormat || CHR(10) || 'contentFormat='
        || o.contentFormat || CHR(10) || 'compressionFormat=' || o.compressionFormat || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_aud(o ORDSYS.ORDAudio) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'description=' || o.description || CHR(10) || 'format=' || o.format || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || 'encoding=' || o.encoding || CHR(10)
        || 'numberOfChannels=' || o.numberOfChannels || CHR(10) || 'samplingRate=' || o.samplingRate
        || CHR(10) || 'sampleSize=' || o.sampleSize || CHR(10) || 'compressionType='
        || o.compressionType || CHR(10) || 'audioDuration=' || o.audioDuration || CHR(10)
        || 'comments=' || a_clob(o.comments) || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_vid(o ORDSYS.ORDVideo) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'description=' || o.description || CHR(10) || 'format=' || o.format || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || 'width=' || o.width || CHR(10) || 'height='
        || o.height || CHR(10) || 'frameResolution=' || o.frameResolution || CHR(10) || 'frameRate='
        || o.frameRate || CHR(10) || 'videoDuration=' || o.videoDuration || CHR(10)
        || 'numberOfFrames=' || o.numberOfFrames || CHR(10) || 'compressionType=' || o.compressionType
        || CHR(10) || 'numberOfColors=' || o.numberOfColors || CHR(10) || 'bitRate=' || o.bitRate
        || CHR(10) || 'comments=' || a_clob(o.comments) || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_doc(o ORDSYS.ORDDoc) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'format=' || o.format || CHR(10) || 'mimeType=' || o.mimeType || CHR(10)
        || 'contentLength=' || o.contentLength || CHR(10) || 'comments=' || a_clob(o.comments)
        || CHR(10) || a_q(o.source);
  END;
  PROCEDURE aus(n VARCHAR2, t VARCHAR2, w VARCHAR2) IS
  BEGIN
    DBMS_OUTPUT.PUT_LINE(n || ' (' || t || '): ' || NVL(w, 'NULL'));
  END;
BEGIN
  SELECT t.dokument INTO o_med FROM ka_dokument t WHERE t.medium_id = 1063;
  -- die Kopie: Inhalt und comments in temporaere LOBs, die Tabelle bleibt unberuehrt
  IF o_med.source IS NOT NULL AND o_med.source.localData IS NOT NULL THEN
    DBMS_LOB.CREATETEMPORARY(l_tmp, TRUE);
    IF DBMS_LOB.GETLENGTH(o_med.source.localData) > 0 THEN
      DBMS_LOB.COPY(l_tmp, o_med.source.localData, DBMS_LOB.GETLENGTH(o_med.source.localData));
    END IF;
    o_med.source.localData := l_tmp;
  END IF;
  IF o_med.comments IS NOT NULL THEN
    DBMS_LOB.CREATETEMPORARY(l_tmpc, TRUE);
    IF DBMS_LOB.GETLENGTH(o_med.comments) > 0 THEN
      DBMS_LOB.COPY(l_tmpc, o_med.comments, DBMS_LOB.GETLENGTH(o_med.comments));
    END IF;
    o_med.comments := l_tmpc;
  END IF;
  v_self := o_med;
  l_vor := a_doc(v_self);
  l_t0 := SYSTIMESTAMP;
  BEGIN
    v_r := v_self.getMimeType();
  EXCEPTION
    WHEN OTHERS THEN
      l_code := SQLCODE;
      l_text := SQLERRM || CHR(10) || DBMS_UTILITY.FORMAT_ERROR_BACKTRACE;
  END;
  l_dt := SYSTIMESTAMP - l_t0;
  l_ms := EXTRACT(DAY FROM l_dt) * 86400000 + EXTRACT(HOUR FROM l_dt) * 3600000
          + EXTRACT(MINUTE FROM l_dt) * 60000 + EXTRACT(SECOND FROM l_dt) * 1000;
  l_nach := a_doc(v_self);
  aus('RETURN', 'VARCHAR2', v_r);
  BEGIN IF DBMS_LOB.ISTEMPORARY(l_tmp) = 1 THEN DBMS_LOB.FREETEMPORARY(l_tmp); END IF; EXCEPTION WHEN OTHERS THEN NULL; END;
  BEGIN IF DBMS_LOB.ISTEMPORARY(l_tmpc) = 1 THEN DBMS_LOB.FREETEMPORARY(l_tmpc); END IF; EXCEPTION WHEN OTHERS THEN NULL; END;
  DBMS_OUTPUT.PUT_LINE('Dauer: ' || ROUND(l_ms, 1) || ' ms');
  IF l_code IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('wirft ' || l_text); END IF;
  IF l_vor IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('vorher:' || CHR(10) || l_vor); END IF;
  IF l_nach IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('nachher:' || CHR(10) || l_nach); END IF;
END;
/
ROLLBACK;

-- ORD_Studio · ORDX-Labor · ORDX ordx.ordx_doc.get_mime_type · D01
-- läuft auf einer Kopie des Objekts; danach ROLLBACK
SET SERVEROUTPUT ON SIZE UNLIMITED
DECLARE
  o_med   ORDSYS.ORDDoc;
  l_tmp   BLOB;
  l_tmpc  CLOB;
  l_t0    TIMESTAMP WITH TIME ZONE;
  l_dt    INTERVAL DAY(3) TO SECOND(6);
  l_code  NUMBER;
  l_text  VARCHAR2(32767);
  l_ms    NUMBER;
  l_vor   VARCHAR2(32767);
  l_nach  VARCHAR2(32767);
  l_aus   CLOB;
  l_blob  BLOB;
  l_clob  CLOB;
  v_p_doc ORDSYS.ORDDOC;
  v_r     VARCHAR2(32767);
  FUNCTION a_lob(l BLOB) RETURN VARCHAR2 IS
  BEGIN
    IF l IS NULL THEN RETURN 'NULL'; END IF;
    RETURN DBMS_LOB.GETLENGTH(l) || ' Byte';
  END;
  FUNCTION a_clob(l CLOB) RETURN VARCHAR2 IS
  BEGIN
    IF l IS NULL THEN RETURN 'NULL'; END IF;
    RETURN DBMS_LOB.GETLENGTH(l) || ' Zeichen';
  END;
  FUNCTION a_bfile(f BFILE) RETURN VARCHAR2 IS
    l_d VARCHAR2(128);
    l_n VARCHAR2(4000);
  BEGIN
    IF f IS NULL THEN RETURN NULL; END IF;
    DBMS_LOB.FILEGETNAME(f, l_d, l_n);
    RETURN l_d || '/' || l_n;
  END;
  FUNCTION a_q(q ORDSYS.ORDSource) RETURN VARCHAR2 IS
  BEGIN
    IF q IS NULL THEN RETURN 'source=NULL'; END IF;
    RETURN 'source.srcType=' || q.srcType || CHR(10) || 'source.srcLocation=' || q.srcLocation
        || CHR(10) || 'source.srcName=' || q.srcName || CHR(10) || 'source.local=' || q.local
        || CHR(10) || 'source.updateTime=' || TO_CHAR(q.updateTime, 'YYYY-MM-DD HH24:MI:SS')
        || CHR(10) || 'source.localData=' || a_lob(q.localData);
  END;
  FUNCTION a_img(o ORDSYS.ORDImage) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'height=' || o.height || CHR(10) || 'width=' || o.width || CHR(10) || 'contentLength='
        || o.contentLength || CHR(10) || 'fileFormat=' || o.fileFormat || CHR(10) || 'contentFormat='
        || o.contentFormat || CHR(10) || 'compressionFormat=' || o.compressionFormat || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_aud(o ORDSYS.ORDAudio) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'description=' || o.description || CHR(10) || 'format=' || o.format || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || 'encoding=' || o.encoding || CHR(10)
        || 'numberOfChannels=' || o.numberOfChannels || CHR(10) || 'samplingRate=' || o.samplingRate
        || CHR(10) || 'sampleSize=' || o.sampleSize || CHR(10) || 'compressionType='
        || o.compressionType || CHR(10) || 'audioDuration=' || o.audioDuration || CHR(10)
        || 'comments=' || a_clob(o.comments) || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_vid(o ORDSYS.ORDVideo) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'description=' || o.description || CHR(10) || 'format=' || o.format || CHR(10)
        || 'mimeType=' || o.mimeType || CHR(10) || 'width=' || o.width || CHR(10) || 'height='
        || o.height || CHR(10) || 'frameResolution=' || o.frameResolution || CHR(10) || 'frameRate='
        || o.frameRate || CHR(10) || 'videoDuration=' || o.videoDuration || CHR(10)
        || 'numberOfFrames=' || o.numberOfFrames || CHR(10) || 'compressionType=' || o.compressionType
        || CHR(10) || 'numberOfColors=' || o.numberOfColors || CHR(10) || 'bitRate=' || o.bitRate
        || CHR(10) || 'comments=' || a_clob(o.comments) || CHR(10) || a_q(o.source);
  END;
  FUNCTION a_doc(o ORDSYS.ORDDoc) RETURN VARCHAR2 IS
  BEGIN
    IF o IS NULL THEN RETURN 'NULL'; END IF;
    RETURN 'format=' || o.format || CHR(10) || 'mimeType=' || o.mimeType || CHR(10)
        || 'contentLength=' || o.contentLength || CHR(10) || 'comments=' || a_clob(o.comments)
        || CHR(10) || a_q(o.source);
  END;
  PROCEDURE aus(n VARCHAR2, t VARCHAR2, w VARCHAR2) IS
  BEGIN
    DBMS_OUTPUT.PUT_LINE(n || ' (' || t || '): ' || NVL(w, 'NULL'));
  END;
BEGIN
  SELECT t.dokument INTO o_med FROM ka_dokument t WHERE t.medium_id = 1063;
  -- die Kopie: Inhalt und comments in temporaere LOBs, die Tabelle bleibt unberuehrt
  IF o_med.source IS NOT NULL AND o_med.source.localData IS NOT NULL THEN
    DBMS_LOB.CREATETEMPORARY(l_tmp, TRUE);
    IF DBMS_LOB.GETLENGTH(o_med.source.localData) > 0 THEN
      DBMS_LOB.COPY(l_tmp, o_med.source.localData, DBMS_LOB.GETLENGTH(o_med.source.localData));
    END IF;
    o_med.source.localData := l_tmp;
  END IF;
  IF o_med.comments IS NOT NULL THEN
    DBMS_LOB.CREATETEMPORARY(l_tmpc, TRUE);
    IF DBMS_LOB.GETLENGTH(o_med.comments) > 0 THEN
      DBMS_LOB.COPY(l_tmpc, o_med.comments, DBMS_LOB.GETLENGTH(o_med.comments));
    END IF;
    o_med.comments := l_tmpc;
  END IF;
  v_p_doc := o_med;
  l_vor := a_doc(v_p_doc);
  l_t0 := SYSTIMESTAMP;
  BEGIN
    v_r := ordx.ordx_doc.get_mime_type(p_doc => v_p_doc);
  EXCEPTION
    WHEN OTHERS THEN
      l_code := SQLCODE;
      l_text := SQLERRM || CHR(10) || DBMS_UTILITY.FORMAT_ERROR_BACKTRACE;
  END;
  l_dt := SYSTIMESTAMP - l_t0;
  l_ms := EXTRACT(DAY FROM l_dt) * 86400000 + EXTRACT(HOUR FROM l_dt) * 3600000
          + EXTRACT(MINUTE FROM l_dt) * 60000 + EXTRACT(SECOND FROM l_dt) * 1000;
  l_nach := a_doc(v_p_doc);
  aus('RETURN', 'VARCHAR2', v_r);
  BEGIN IF DBMS_LOB.ISTEMPORARY(l_tmp) = 1 THEN DBMS_LOB.FREETEMPORARY(l_tmp); END IF; EXCEPTION WHEN OTHERS THEN NULL; END;
  BEGIN IF DBMS_LOB.ISTEMPORARY(l_tmpc) = 1 THEN DBMS_LOB.FREETEMPORARY(l_tmpc); END IF; EXCEPTION WHEN OTHERS THEN NULL; END;
  DBMS_OUTPUT.PUT_LINE('Dauer: ' || ROUND(l_ms, 1) || ' ms');
  IF l_code IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('wirft ' || l_text); END IF;
  IF l_vor IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('vorher:' || CHR(10) || l_vor); END IF;
  IF l_nach IS NOT NULL THEN DBMS_OUTPUT.PUT_LINE('nachher:' || CHR(10) || l_nach); END IF;
END;
/
ROLLBACK;

