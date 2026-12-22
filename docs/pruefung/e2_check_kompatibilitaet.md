## Methoden, live geprüft

Stand: 22.12.2026 21:41. Erzeugt vom Prüfstand des ORD_Studio: je Methode der ORDSYS-Typen und der Pakete `ORD_*`, ab ORDX 0.6.0 auch von SQL/MM Still Image (ohne Konstruktoren), die Überladungen, was sie in Oracle 21c tun, der ORDX-Ersatz und was er tut – jede Fassung einmal aufgerufen, auf einer Kopie mit ROLLBACK.

Legende: ✅ läuft · ❌ wirft (ORDSYS: SQLCODE 1) · ⚠ ORDX-Meldung oder Fehler der Eingabe (Vorgaben NULL) · – nicht aufgerufen

| ORDSYS | ORDX | Umfang | später |
|---|---|---|---|
| `ORDSource` | `ORDX_SOURCE` | 25 von 25 | – |
| `ORDImage` | `ORDX_IMAGE` | 40 von 40 | – |
| `ORDAudio` | `ORDX_AUDIO` | 61 von 61 | – |
| `ORDVideo` | `ORDX_VIDEO` | 66 von 66 | – |
| `ORDDoc` | `ORDX_DOC` | 31 von 31 | – |
| `ORD_IMAGE` | `ORDX_IMAGE` | 17 von 17 | – |
| `ORD_AUDIO` | `ORDX_AUDIO` | 3 von 3 | – |
| `ORD_VIDEO` | `ORDX_VIDEO` | 3 von 3 | – |
| `ORD_DOC` | `ORDX_DOC` | 3 von 3 | – |
| `SI_StillImage` | `ORDX_SI` | 11 von 11 | – |
| `SI_Color` | `ORDX_SI` | 1 von 1 | – |
| `SI_AverageColor` | `ORDX_SI` | 1 von 1 | – |
| `SI_ColorHistogram` | `ORDX_SI` | 2 von 2 | – |
| `SI_PositionalColor` | `ORDX_SI` | 1 von 1 | – |
| `SI_Texture` | `ORDX_SI` | 1 von 1 | – |
| `SI_FeatureList` | `ORDX_SI` | 10 von 10 | – |
| `SQL/MM` | `ORDX_SI` | 39 von 39 | – |

### ORDSource

| Methode | Überladungen | 21c | ORDX | Ersatz |
|---|:---:|:---:|:---:|---|
| `clearLocal` | 1 | ❌ | ✅ | `ordx.ordx_source.clear_local` |
| `close` | 1 | ❌ | ✅ | `ordx.ordx_source.close` |
| `deleteLocalContent` | 1 | ❌ | ✅ | `ordx.ordx_source.delete_local_content` |
| `export` | 1 | – | – | `ordx.ordx_source.export (2)` |
| `getBfile` | 1 | ❌ | ✅ | `ordx.ordx_source.get_bfile` |
| `getContentInTempLob` | 1 | ❌ | ✅ | `ordx.ordx_source.get_content_in_temp_lob` |
| `getContentLength` | 1 | ❌ | ✅ | `ordx.ordx_source.get_content_length` |
| `getLocalContent` | 1 | ❌ | ✅ | `ordx.ordx_source.get_local_content` |
| `getSourceAddress` | 1 | ❌ | ✅ | `ordx.ordx_source.get_source_address` |
| `getSourceInformation` | 1 | ❌ | ✅ | `ordx.ordx_source.get_source_information` |
| `getSourceLocation` | 1 | ❌ | ✅ | `ordx.ordx_source.get_source_location` |
| `getSourceName` | 1 | ❌ | ✅ | `ordx.ordx_source.get_source_name` |
| `getSourceType` | 1 | ❌ | ✅ | `ordx.ordx_source.get_source_type` |
| `getUpdateTime` | 1 | ❌ | ✅ | `ordx.ordx_source.get_update_time` |
| `import` | 2 | ❌ | ✅ | `ordx.ordx_source.import (2)` |
| `importFrom` | 2 | ❌ | ⚠ | `ordx.ordx_source.import_from (3)` |
| `isLocal` | 1 | ❌ | ✅ | `ordx.ordx_source.is_local` |
| `open` | 1 | ❌ | ✅ | `ordx.ordx_source.open` |
| `processCommand` | 1 | ❌ | ⚠ | `ordx.ordx_source.process_command` |
| `read` | 1 | ❌ | ⚠ | `ordx.ordx_source.read` |
| `setLocal` | 1 | ❌ | ✅ | `ordx.ordx_source.set_local` |
| `setSourceInformation` | 1 | ❌ | ✅ | `ordx.ordx_source.set_source_information` |
| `setUpdateTime` | 1 | ❌ | ✅ | `ordx.ordx_source.set_update_time` |
| `trim` | 1 | ❌ | ⚠ | `ordx.ordx_source.trim` |
| `write` | 1 | ❌ | ⚠ | `ordx.ordx_source.write` |

### ORDImage

| Methode | Überladungen | 21c | ORDX | Ersatz |
|---|:---:|:---:|:---:|---|
| `applyWatermark` | 6 | – | – | `ordx.ordx_image.apply_watermark (6)` |
| `checkProperties` | 1 | ❌ | ✅ | `ordx.ordx_image.check_properties`, `ordx.ordx_image.check_properties_nr` |
| `clearLocal` | 1 | ❌ | ✅ | `ordx.ordx_image.clear_local` |
| `closeSource` | 1 | ❌ | ✅ | `ordx.ordx_image.close_source` |
| `copy` | 1 | ❌ | ✅ | `ordx.ordx_image.copy` |
| `deleteContent` | 1 | ❌ | ✅ | `ordx.ordx_image.delete_content` |
| `export` | 2 | – | – | `ordx.ordx_image.export (3)` |
| `getBfile` | 1 | ❌ | ✅ | `ordx.ordx_image.get_bfile` |
| `getCompressionFormat` | 1 | ❌ | ✅ | `ordx.ordx_image.get_compression_format` |
| `getContent` | 1 | ❌ | ✅ | `ordx.ordx_image.get_content` |
| `getContentFormat` | 1 | ❌ | ✅ | `ordx.ordx_image.get_content_format` |
| `getContentLength` | 1 | ❌ | ✅ | `ordx.ordx_image.get_content_length` |
| `getFileFormat` | 1 | ❌ | ✅ | `ordx.ordx_image.get_file_format` |
| `getHeight` | 1 | ❌ | ✅ | `ordx.ordx_image.get_height` |
| `getMetadata` | 3 | ❌ | ✅ | `ordx.ordx_image.get_metadata (3)` |
| `getMimeType` | 1 | ❌ | ✅ | `ordx.ordx_image.get_mime_type` |
| `getProperties` | 4 | ❌ | ✅ | `ordx.ordx_image.get_properties (6)` |
| `getSource` | 1 | ❌ | ✅ | `ordx.ordx_image.get_source` |
| `getSourceLocation` | 1 | ❌ | ✅ | `ordx.ordx_image.get_source_location` |
| `getSourceName` | 1 | ❌ | ✅ | `ordx.ordx_image.get_source_name` |
| `getSourceType` | 1 | ❌ | ✅ | `ordx.ordx_image.get_source_type` |
| `getUpdateTime` | 1 | ❌ | ✅ | `ordx.ordx_image.get_update_time` |
| `getWidth` | 1 | ❌ | ✅ | `ordx.ordx_image.get_width` |
| `import` | 1 | ❌ | ✅ | `ordx.ordx_image.import` |
| `importFrom` | 3 | ❌ | ⚠ | `ordx.ordx_image.import_from (3)` |
| `init` | 2 | ❌ | ✅ | `ordx.ordx_image.init (2)` |
| `isLocal` | 1 | ❌ | ✅ | `ordx.ordx_image.is_local` |
| `openSource` | 1 | ❌ | ✅ | `ordx.ordx_image.open_source` |
| `process` | 3 | ❌ | ✅ | `ordx.ordx_image.process (3)` |
| `processCopy` | 5 | ❌ | ✅ | `ordx.ordx_image.process_copy (5)` |
| `processSourceCommand` | 1 | ❌ | ⚠ | `ordx.ordx_image.process_source_command` |
| `putMetadata` | 3 | ❌ | ✅ | `ordx.ordx_image.put_metadata (3)` |
| `readFromSource` | 1 | ❌ | ⚠ | `ordx.ordx_image.read_from_source` |
| `setLocal` | 1 | ❌ | ✅ | `ordx.ordx_image.set_local` |
| `setMimeType` | 1 | ❌ | ⚠ | `ordx.ordx_image.set_mime_type` |
| `setProperties` | 2 | ❌ | ✅ | `ordx.ordx_image.set_properties (2)` |
| `setSource` | 1 | ❌ | ✅ | `ordx.ordx_image.set_source` |
| `setUpdateTime` | 1 | ❌ | ✅ | `ordx.ordx_image.set_update_time` |
| `trimSource` | 1 | ❌ | ⚠ | `ordx.ordx_image.trim_source` |
| `writeToSource` | 1 | ❌ | ⚠ | `ordx.ordx_image.write_to_source` |

### ORDAudio

| Methode | Überladungen | 21c | ORDX | Ersatz |
|---|:---:|:---:|:---:|---|
| `appendToComments` | 1 | ❌ | ⚠ | `ordx.ordx_audio.append_to_comments` |
| `checkProperties` | 1 | ❌ | ✅ | `ordx.ordx_audio.check_properties`, `ordx.ordx_audio.check_properties_nr` |
| `clearLocal` | 1 | ❌ | ✅ | `ordx.ordx_audio.clear_local` |
| `closeSource` | 1 | ❌ | ✅ | `ordx.ordx_audio.close_source` |
| `compareComments` | 1 | ❌ | ✅ | `ordx.ordx_audio.compare_comments` |
| `copyCommentsOut` | 1 | ❌ | ⚠ | `ordx.ordx_audio.copy_comments_out` |
| `deleteComments` | 1 | ❌ | ✅ | `ordx.ordx_audio.delete_comments` |
| `deleteContent` | 1 | ❌ | ✅ | `ordx.ordx_audio.delete_content` |
| `eraseFromComments` | 1 | ❌ | ⚠ | `ordx.ordx_audio.erase_from_comments` |
| `export` | 2 | – | – | `ordx.ordx_audio.export (3)` |
| `getAllAttributes` | 1 | ❌ | ✅ | `ordx.ordx_audio.get_all_attributes` |
| `getAttribute` | 1 | ❌ | ✅ | `ordx.ordx_audio.get_attribute` |
| `getAudioDuration` | 1 | ❌ | ✅ | `ordx.ordx_audio.get_audio_duration` |
| `getBfile` | 1 | ❌ | ✅ | `ordx.ordx_audio.get_bfile` |
| `getCommentLength` | 1 | ❌ | ✅ | `ordx.ordx_audio.get_comment_length` |
| `getCompressionType` | 1 | ❌ | ✅ | `ordx.ordx_audio.get_compression_type` |
| `getContent` | 1 | ❌ | ✅ | `ordx.ordx_audio.get_content` |
| `getContentInLob` | 1 | ❌ | ✅ | `ordx.ordx_audio.get_content_in_lob` |
| `getContentLength` | 2 | ❌ | ✅ | `ordx.ordx_audio.get_content_length` |
| `getDescription` | 1 | ❌ | ✅ | `ordx.ordx_audio.get_description` |
| `getEncoding` | 1 | ❌ | ✅ | `ordx.ordx_audio.get_encoding` |
| `getFormat` | 1 | ❌ | ✅ | `ordx.ordx_audio.get_format` |
| `getMimeType` | 1 | ❌ | ✅ | `ordx.ordx_audio.get_mime_type` |
| `getNumberOfChannels` | 1 | ❌ | ✅ | `ordx.ordx_audio.get_number_of_channels` |
| `getProperties` | 4 | ❌ | ✅ | `ordx.ordx_audio.get_properties (6)` |
| `getSampleSize` | 1 | ❌ | ✅ | `ordx.ordx_audio.get_sample_size` |
| `getSamplingRate` | 1 | ❌ | ✅ | `ordx.ordx_audio.get_sampling_rate` |
| `getSource` | 1 | ❌ | ✅ | `ordx.ordx_audio.get_source` |
| `getSourceLocation` | 1 | ❌ | ✅ | `ordx.ordx_audio.get_source_location` |
| `getSourceName` | 1 | ❌ | ✅ | `ordx.ordx_audio.get_source_name` |
| `getSourceType` | 1 | ❌ | ✅ | `ordx.ordx_audio.get_source_type` |
| `getUpdateTime` | 1 | ❌ | ✅ | `ordx.ordx_audio.get_update_time` |
| `import` | 1 | ❌ | ✅ | `ordx.ordx_audio.import` |
| `importFrom` | 3 | ❌ | ⚠ | `ordx.ordx_audio.import_from (3)` |
| `init` | 2 | ❌ | ✅ | `ordx.ordx_audio.init (2)` |
| `isLocal` | 1 | ❌ | ✅ | `ordx.ordx_audio.is_local` |
| `loadCommentsFromFile` | 1 | ❌ | ⚠ | `ordx.ordx_audio.load_comments_from_file` |
| `locateInComments` | 1 | ❌ | ✅ | `ordx.ordx_audio.locate_in_comments` |
| `openSource` | 1 | ❌ | ✅ | `ordx.ordx_audio.open_source` |
| `processAudioCommand` | 1 | ❌ | ⚠ | `ordx.ordx_audio.process_audio_command` |
| `processSourceCommand` | 1 | ❌ | ⚠ | `ordx.ordx_audio.process_source_command` |
| `readFromComments` | 1 | ❌ | ⚠ | `ordx.ordx_audio.read_from_comments` |
| `readFromSource` | 1 | ❌ | ⚠ | `ordx.ordx_audio.read_from_source` |
| `setAudioDuration` | 1 | ❌ | ⚠ | `ordx.ordx_audio.set_audio_duration` |
| `setCompressionType` | 1 | ❌ | ⚠ | `ordx.ordx_audio.set_compression_type` |
| `setDescription` | 1 | ❌ | ✅ | `ordx.ordx_audio.set_description` |
| `setEncoding` | 1 | ❌ | ⚠ | `ordx.ordx_audio.set_encoding` |
| `setFormat` | 1 | ❌ | ⚠ | `ordx.ordx_audio.set_format` |
| `setKnownAttributes` | 1 | ❌ | ✅ | `ordx.ordx_audio.set_known_attributes` |
| `setLocal` | 1 | ❌ | ✅ | `ordx.ordx_audio.set_local` |
| `setMimeType` | 1 | ❌ | ⚠ | `ordx.ordx_audio.set_mime_type` |
| `setNumberOfChannels` | 1 | ❌ | ⚠ | `ordx.ordx_audio.set_number_of_channels` |
| `setProperties` | 2 | ❌ | ✅ | `ordx.ordx_audio.set_properties (3)` |
| `setSampleSize` | 1 | ❌ | ⚠ | `ordx.ordx_audio.set_sample_size` |
| `setSamplingRate` | 1 | ❌ | ⚠ | `ordx.ordx_audio.set_sampling_rate` |
| `setSource` | 1 | ❌ | ✅ | `ordx.ordx_audio.set_source` |
| `setUpdateTime` | 1 | ❌ | ✅ | `ordx.ordx_audio.set_update_time` |
| `trimComments` | 1 | ❌ | ⚠ | `ordx.ordx_audio.trim_comments` |
| `trimSource` | 1 | ❌ | ⚠ | `ordx.ordx_audio.trim_source` |
| `writeToComments` | 1 | ❌ | ⚠ | `ordx.ordx_audio.write_to_comments` |
| `writeToSource` | 1 | ❌ | ⚠ | `ordx.ordx_audio.write_to_source` |

### ORDVideo

| Methode | Überladungen | 21c | ORDX | Ersatz |
|---|:---:|:---:|:---:|---|
| `appendToComments` | 1 | ❌ | ⚠ | `ordx.ordx_video.append_to_comments` |
| `checkProperties` | 1 | ❌ | ✅ | `ordx.ordx_video.check_properties`, `ordx.ordx_video.check_properties_nr` |
| `clearLocal` | 1 | ❌ | ✅ | `ordx.ordx_video.clear_local` |
| `closeSource` | 1 | ❌ | ✅ | `ordx.ordx_video.close_source` |
| `compareComments` | 1 | ❌ | ✅ | `ordx.ordx_video.compare_comments` |
| `copyCommentsOut` | 1 | ❌ | ⚠ | `ordx.ordx_video.copy_comments_out` |
| `deleteComments` | 1 | ❌ | ✅ | `ordx.ordx_video.delete_comments` |
| `deleteContent` | 1 | ❌ | ✅ | `ordx.ordx_video.delete_content` |
| `eraseFromComments` | 1 | ❌ | ⚠ | `ordx.ordx_video.erase_from_comments` |
| `export` | 2 | – | – | `ordx.ordx_video.export (3)` |
| `getAllAttributes` | 1 | ❌ | ✅ | `ordx.ordx_video.get_all_attributes` |
| `getAttribute` | 1 | ❌ | ✅ | `ordx.ordx_video.get_attribute` |
| `getBfile` | 1 | ❌ | ✅ | `ordx.ordx_video.get_bfile` |
| `getBitRate` | 1 | ❌ | ✅ | `ordx.ordx_video.get_bit_rate` |
| `getCommentLength` | 1 | ❌ | ✅ | `ordx.ordx_video.get_comment_length` |
| `getCompressionType` | 1 | ❌ | ✅ | `ordx.ordx_video.get_compression_type` |
| `getContent` | 1 | ❌ | ✅ | `ordx.ordx_video.get_content` |
| `getContentInLob` | 1 | ❌ | ✅ | `ordx.ordx_video.get_content_in_lob` |
| `getContentLength` | 2 | ❌ | ✅ | `ordx.ordx_video.get_content_length` |
| `getDescription` | 1 | ❌ | ✅ | `ordx.ordx_video.get_description` |
| `getFormat` | 1 | ❌ | ✅ | `ordx.ordx_video.get_format` |
| `getFrameRate` | 1 | ❌ | ✅ | `ordx.ordx_video.get_frame_rate` |
| `getFrameResolution` | 1 | ❌ | ✅ | `ordx.ordx_video.get_frame_resolution` |
| `getFrameSize` | 1 | ❌ | ✅ | `ordx.ordx_video.get_frame_size` |
| `getMimeType` | 1 | ❌ | ✅ | `ordx.ordx_video.get_mime_type` |
| `getNumberOfColors` | 1 | ❌ | ✅ | `ordx.ordx_video.get_number_of_colors` |
| `getNumberOfFrames` | 1 | ❌ | ✅ | `ordx.ordx_video.get_number_of_frames` |
| `getProperties` | 4 | ❌ | ✅ | `ordx.ordx_video.get_properties (6)` |
| `getSource` | 1 | ❌ | ✅ | `ordx.ordx_video.get_source` |
| `getSourceLocation` | 1 | ❌ | ✅ | `ordx.ordx_video.get_source_location` |
| `getSourceName` | 1 | ❌ | ✅ | `ordx.ordx_video.get_source_name` |
| `getSourceObject` | 1 | ❌ | ✅ | `ordx.ordx_video.get_source_object` |
| `getSourceType` | 1 | ❌ | ✅ | `ordx.ordx_video.get_source_type` |
| `getUpdateTime` | 1 | ❌ | ✅ | `ordx.ordx_video.get_update_time` |
| `getVideoDuration` | 1 | ❌ | ✅ | `ordx.ordx_video.get_video_duration` |
| `import` | 1 | ❌ | ✅ | `ordx.ordx_video.import` |
| `importFrom` | 3 | ❌ | ⚠ | `ordx.ordx_video.import_from (3)` |
| `init` | 2 | ❌ | ✅ | `ordx.ordx_video.init (2)` |
| `isLocal` | 1 | ❌ | ✅ | `ordx.ordx_video.is_local` |
| `loadCommentsFromFile` | 1 | ❌ | ⚠ | `ordx.ordx_video.load_comments_from_file` |
| `locateInComments` | 1 | ❌ | ✅ | `ordx.ordx_video.locate_in_comments` |
| `openSource` | 1 | ❌ | ✅ | `ordx.ordx_video.open_source` |
| `processSourceCommand` | 1 | ❌ | ⚠ | `ordx.ordx_video.process_source_command` |
| `processVideoCommand` | 1 | ❌ | ⚠ | `ordx.ordx_video.process_video_command` |
| `readFromComments` | 1 | ❌ | ⚠ | `ordx.ordx_video.read_from_comments` |
| `readFromSource` | 1 | ❌ | ⚠ | `ordx.ordx_video.read_from_source` |
| `setBitRate` | 1 | ❌ | ⚠ | `ordx.ordx_video.set_bit_rate` |
| `setCompressionType` | 1 | ❌ | ⚠ | `ordx.ordx_video.set_compression_type` |
| `setDescription` | 1 | ❌ | ✅ | `ordx.ordx_video.set_description` |
| `setFormat` | 1 | ❌ | ⚠ | `ordx.ordx_video.set_format` |
| `setFrameRate` | 1 | ❌ | ⚠ | `ordx.ordx_video.set_frame_rate` |
| `setFrameResolution` | 1 | ❌ | ⚠ | `ordx.ordx_video.set_frame_resolution` |
| `setFrameSize` | 1 | ❌ | ⚠ | `ordx.ordx_video.set_frame_size` |
| `setKnownAttributes` | 1 | ❌ | ✅ | `ordx.ordx_video.set_known_attributes` |
| `setLocal` | 1 | ❌ | ✅ | `ordx.ordx_video.set_local` |
| `setMimeType` | 1 | ❌ | ⚠ | `ordx.ordx_video.set_mime_type` |
| `setNumberOfColors` | 1 | ❌ | ⚠ | `ordx.ordx_video.set_number_of_colors` |
| `setNumberOfFrames` | 1 | ❌ | ⚠ | `ordx.ordx_video.set_number_of_frames` |
| `setProperties` | 2 | ❌ | ✅ | `ordx.ordx_video.set_properties (3)` |
| `setSource` | 1 | ❌ | ✅ | `ordx.ordx_video.set_source` |
| `setUpdateTime` | 1 | ❌ | ✅ | `ordx.ordx_video.set_update_time` |
| `setVideoDuration` | 1 | ❌ | ⚠ | `ordx.ordx_video.set_video_duration` |
| `trimComments` | 1 | ❌ | ⚠ | `ordx.ordx_video.trim_comments` |
| `trimSource` | 1 | ❌ | ⚠ | `ordx.ordx_video.trim_source` |
| `writeToComments` | 1 | ❌ | ⚠ | `ordx.ordx_video.write_to_comments` |
| `writeToSource` | 1 | ❌ | ⚠ | `ordx.ordx_video.write_to_source` |

### ORDDoc

| Methode | Überladungen | 21c | ORDX | Ersatz |
|---|:---:|:---:|:---:|---|
| `clearLocal` | 1 | ❌ | ✅ | `ordx.ordx_doc.clear_local` |
| `closeSource` | 1 | ❌ | ✅ | `ordx.ordx_doc.close_source` |
| `deleteContent` | 1 | ❌ | ✅ | `ordx.ordx_doc.delete_content` |
| `export` | 2 | – | – | `ordx.ordx_doc.export (3)` |
| `getBfile` | 1 | ❌ | ✅ | `ordx.ordx_doc.get_bfile` |
| `getContent` | 1 | ❌ | ✅ | `ordx.ordx_doc.get_content` |
| `getContentInLob` | 1 | ❌ | ✅ | `ordx.ordx_doc.get_content_in_lob` |
| `getContentLength` | 1 | ❌ | ✅ | `ordx.ordx_doc.get_content_length` |
| `getFormat` | 1 | ❌ | ✅ | `ordx.ordx_doc.get_format` |
| `getMimeType` | 1 | ❌ | ✅ | `ordx.ordx_doc.get_mime_type` |
| `getProperties` | 4 | ❌ | ✅ | `ordx.ordx_doc.get_properties (6)` |
| `getSource` | 1 | ❌ | ✅ | `ordx.ordx_doc.get_source` |
| `getSourceLocation` | 1 | ❌ | ✅ | `ordx.ordx_doc.get_source_location` |
| `getSourceName` | 1 | ❌ | ✅ | `ordx.ordx_doc.get_source_name` |
| `getSourceType` | 1 | ❌ | ✅ | `ordx.ordx_doc.get_source_type` |
| `getUpdateTime` | 1 | ❌ | ✅ | `ordx.ordx_doc.get_update_time` |
| `import` | 1 | ❌ | ✅ | `ordx.ordx_doc.import` |
| `importFrom` | 3 | ❌ | ⚠ | `ordx.ordx_doc.import_from (3)` |
| `init` | 2 | ❌ | ✅ | `ordx.ordx_doc.init (2)` |
| `isLocal` | 1 | ❌ | ✅ | `ordx.ordx_doc.is_local` |
| `openSource` | 1 | ❌ | ✅ | `ordx.ordx_doc.open_source` |
| `processSourceCommand` | 1 | ❌ | ⚠ | `ordx.ordx_doc.process_source_command` |
| `readFromSource` | 1 | ❌ | ⚠ | `ordx.ordx_doc.read_from_source` |
| `setFormat` | 1 | ❌ | ⚠ | `ordx.ordx_doc.set_format` |
| `setLocal` | 1 | ❌ | ✅ | `ordx.ordx_doc.set_local` |
| `setMimeType` | 1 | ❌ | ⚠ | `ordx.ordx_doc.set_mime_type` |
| `setProperties` | 1 | ❌ | ✅ | `ordx.ordx_doc.set_properties (3)` |
| `setSource` | 1 | ❌ | ✅ | `ordx.ordx_doc.set_source` |
| `setUpdateTime` | 1 | ❌ | ✅ | `ordx.ordx_doc.set_update_time` |
| `trimSource` | 1 | ❌ | ⚠ | `ordx.ordx_doc.trim_source` |
| `writeToSource` | 1 | ❌ | ⚠ | `ordx.ordx_doc.write_to_source` |

### ORD_IMAGE

| Methode | Überladungen | 21c | ORDX | Ersatz |
|---|:---:|:---:|:---:|---|
| `applyWatermark` | 4 | – | – | `ordx.ordx_image.apply_watermark (6)` |
| `convert` | 3 | ❌ | ⚠ | `ordx.ordx_image.convert (3)` |
| `crop` | 3 | ❌ | ⚠ | `ordx.ordx_image.crop (3)` |
| `export` | 1 | – | – | `ordx.ordx_image.export (3)` |
| `flip` | 3 | ❌ | ✅ | `ordx.ordx_image.flip (3)` |
| `getMetadata` | 2 | ❌ | ✅ | `ordx.ordx_image.get_metadata (3)` |
| `getProperties` | 4 | ❌ | ✅ | `ordx.ordx_image.get_properties (6)` |
| `grayscale` | 3 | ❌ | ✅ | `ordx.ordx_image.grayscale (3)` |
| `importFrom` | 2 | ❌ | ⚠ | `ordx.ordx_image.import_from (3)` |
| `mirror` | 3 | ❌ | ✅ | `ordx.ordx_image.mirror (3)` |
| `page` | 3 | ❌ | ⚠ | `ordx.ordx_image.page (3)` |
| `process` | 1 | ❌ | ✅ | `ordx.ordx_image.process (3)` |
| `processCopy` | 2 | ❌ | ✅ | `ordx.ordx_image.process_copy (5)` |
| `putMetadata` | 2 | ❌ | ✅ | `ordx.ordx_image.put_metadata (3)` |
| `rotate` | 3 | ❌ | ⚠ | `ordx.ordx_image.rotate (3)` |
| `scale` | 6 | ❌ | ⚠ | `ordx.ordx_image.scale (6)` |
| `thumbnail` | 3 | ❌ | ✅ | `ordx.ordx_image.thumbnail (3)` |

### ORD_AUDIO

| Methode | Überladungen | 21c | ORDX | Ersatz |
|---|:---:|:---:|:---:|---|
| `export` | 1 | – | – | `ordx.ordx_audio.export (3)` |
| `getProperties` | 4 | ❌ | ✅ | `ordx.ordx_audio.get_properties (6)` |
| `importFrom` | 2 | ❌ | ⚠ | `ordx.ordx_audio.import_from (3)` |

### ORD_VIDEO

| Methode | Überladungen | 21c | ORDX | Ersatz |
|---|:---:|:---:|:---:|---|
| `export` | 1 | – | – | `ordx.ordx_video.export (3)` |
| `getProperties` | 4 | ❌ | ✅ | `ordx.ordx_video.get_properties (6)` |
| `importFrom` | 2 | ❌ | ⚠ | `ordx.ordx_video.import_from (3)` |

### ORD_DOC

| Methode | Überladungen | 21c | ORDX | Ersatz |
|---|:---:|:---:|:---:|---|
| `export` | 1 | – | – | `ordx.ordx_doc.export (3)` |
| `getProperties` | 4 | ❌ | ✅ | `ordx.ordx_doc.get_properties (6)` |
| `importFrom` | 2 | ❌ | ⚠ | `ordx.ordx_doc.import_from (3)` |

### SI_StillImage

| Methode | Überladungen | 21c | ORDX | Ersatz |
|---|:---:|:---:|:---:|---|
| `SI_ChangeFormat` | 1 | ❌ | ✅ | `ordx.ordx_si.si_change_format` |
| `SI_ClearFeatures` | 1 | ❌ | ✅ | `ordx.ordx_si.si_clear_features` |
| `SI_Content` | 1 | ❌ | ✅ | `ordx.ordx_si.si_content` |
| `SI_ContentLength` | 1 | ❌ | ✅ | `ordx.ordx_si.si_content_length` |
| `SI_Format` | 1 | ❌ | ✅ | `ordx.ordx_si.si_format` |
| `SI_Height` | 1 | ❌ | ✅ | `ordx.ordx_si.si_height` |
| `SI_InitFeatures` | 1 | ❌ | ✅ | `ordx.ordx_si.si_init_features` |
| `SI_RetainFeatures` | 1 | ❌ | ✅ | `ordx.ordx_si.si_retain_features` |
| `SI_SetContent` | 1 | ❌ | ✅ | `ordx.ordx_si.si_set_content` |
| `SI_Thumbnail` | 2 | ❌ | ✅ | `ordx.ordx_si.si_thumbnail (2)` |
| `SI_Width` | 1 | ❌ | ✅ | `ordx.ordx_si.si_width` |

### SI_Color

| Methode | Überladungen | 21c | ORDX | Ersatz |
|---|:---:|:---:|:---:|---|
| `SI_RGBColor` | 1 | ❌ | ✅ | `ordx.ordx_si.si_rgb_color` |

### SI_AverageColor

| Methode | Überladungen | 21c | ORDX | Ersatz |
|---|:---:|:---:|:---:|---|
| `SI_Score` | 1 | ❌ | ✅ | `ordx.ordx_si.si_score (5)` |

### SI_ColorHistogram

| Methode | Überladungen | 21c | ORDX | Ersatz |
|---|:---:|:---:|:---:|---|
| `SI_Append` | 1 | ❌ | ✅ | `ordx.ordx_si.si_append` |
| `SI_Score` | 1 | ❌ | ✅ | `ordx.ordx_si.si_score (5)` |

### SI_PositionalColor

| Methode | Überladungen | 21c | ORDX | Ersatz |
|---|:---:|:---:|:---:|---|
| `SI_Score` | 1 | ❌ | ✅ | `ordx.ordx_si.si_score (5)` |

### SI_Texture

| Methode | Überladungen | 21c | ORDX | Ersatz |
|---|:---:|:---:|:---:|---|
| `SI_Score` | 1 | ❌ | ✅ | `ordx.ordx_si.si_score (5)` |

### SI_FeatureList

| Methode | Überladungen | 21c | ORDX | Ersatz |
|---|:---:|:---:|:---:|---|
| `SI_AvgClrFtr` | 1 | ❌ | ✅ | `ordx.ordx_si.si_avg_clr_ftr` |
| `SI_AvgClrFtrWght` | 1 | ❌ | ✅ | `ordx.ordx_si.si_avg_clr_ftr_wght` |
| `SI_ClrHstgrFtr` | 1 | ❌ | ✅ | `ordx.ordx_si.si_clr_hstgr_ftr` |
| `SI_ClrHstgrFtrWght` | 1 | ❌ | ✅ | `ordx.ordx_si.si_clr_hstgr_ftr_wght` |
| `SI_PstnlClrFtr` | 1 | ❌ | ✅ | `ordx.ordx_si.si_pstnl_clr_ftr` |
| `SI_PstnlClrFtrWght` | 1 | ❌ | ✅ | `ordx.ordx_si.si_pstnl_clr_ftr_wght` |
| `SI_Score` | 1 | ❌ | ✅ | `ordx.ordx_si.si_score (5)` |
| `SI_SetFeature` | 4 | ❌ | ✅ | `ordx.ordx_si.si_set_feature (4)` |
| `SI_TextureFtr` | 1 | ❌ | ✅ | `ordx.ordx_si.si_texture_ftr` |
| `SI_TextureFtrWght` | 1 | ❌ | ✅ | `ordx.ordx_si.si_texture_ftr_wght` |

### SQL/MM

| Methode | Überladungen | 21c | ORDX | Ersatz |
|---|:---:|:---:|:---:|---|
| `ORA_SI_MkStillImage` | 1 | ❌ | ✅ | `ordx.ordx_si.ora_si_mk_still_image` |
| `SI_AppendClrHstgr` | 1 | ❌ | ✅ | `ordx.ordx_si.si_append_clr_hstgr` |
| `SI_ArrayClrHstgr` | 1 | ❌ | ✅ | `ordx.ordx_si.si_array_clr_hstgr` |
| `SI_ChgContent` | 1 | ❌ | ✅ | `ordx.ordx_si.si_chg_content` |
| `SI_ConvertFormat` | 1 | ❌ | ✅ | `ordx.ordx_si.si_convert_format` |
| `SI_FindAvgClr` | 1 | ❌ | ✅ | `ordx.ordx_si.si_find_avg_clr` |
| `SI_FindClrHstgr` | 1 | ❌ | ✅ | `ordx.ordx_si.si_find_clr_hstgr` |
| `SI_FindPstnlClr` | 1 | ❌ | ✅ | `ordx.ordx_si.si_find_pstnl_clr` |
| `SI_FindTexture` | 1 | ❌ | ✅ | `ordx.ordx_si.si_find_texture` |
| `SI_GetAvgClrFtr` | 1 | ❌ | ✅ | `ordx.ordx_si.si_get_avg_clr_ftr` |
| `SI_GetAvgClrFtrW` | 1 | ❌ | ✅ | `ordx.ordx_si.si_get_avg_clr_ftr_w` |
| `SI_GetClrHstgrFtr` | 1 | ❌ | ✅ | `ordx.ordx_si.si_get_clr_hstgr_ftr` |
| `SI_GetClrHstgrFtrW` | 1 | ❌ | ✅ | `ordx.ordx_si.si_get_clr_hstgr_ftr_w` |
| `SI_GetContent` | 1 | ❌ | ✅ | `ordx.ordx_si.si_get_content` |
| `SI_GetContentLngth` | 1 | ❌ | ✅ | `ordx.ordx_si.si_get_content_lngth` |
| `SI_GetFormat` | 1 | ❌ | ✅ | `ordx.ordx_si.si_get_format` |
| `SI_GetHeight` | 1 | ❌ | ✅ | `ordx.ordx_si.si_get_height` |
| `SI_GetPstnlClrFtr` | 1 | ❌ | ✅ | `ordx.ordx_si.si_get_pstnl_clr_ftr` |
| `SI_GetPstnlClrFtrW` | 1 | ❌ | ✅ | `ordx.ordx_si.si_get_pstnl_clr_ftr_w` |
| `SI_GetSizedThmbnl` | 1 | ❌ | ✅ | `ordx.ordx_si.si_get_sized_thmbnl (4)` |
| `SI_GetTextureFtr` | 1 | ❌ | ✅ | `ordx.ordx_si.si_get_texture_ftr` |
| `SI_GetTextureFtrW` | 1 | ❌ | ✅ | `ordx.ordx_si.si_get_texture_ftr_w` |
| `SI_GetThmbnl` | 1 | ❌ | ✅ | `ordx.ordx_si.si_get_thmbnl (4)` |
| `SI_GetWidth` | 1 | ❌ | ✅ | `ordx.ordx_si.si_get_width` |
| `SI_MkAvgClr` | 1 | ❌ | ✅ | `ordx.ordx_si.si_mk_avg_clr` |
| `SI_MkClrHstgr` | 1 | ❌ | ✅ | `ordx.ordx_si.si_mk_clr_hstgr` |
| `SI_MkFtrList` | 1 | ❌ | ✅ | `ordx.ordx_si.si_mk_ftr_list` |
| `SI_MkRGBClr` | 1 | ❌ | ✅ | `ordx.ordx_si.si_mk_rgb_clr` |
| `SI_MkStillImage1` | 1 | ❌ | ✅ | `ordx.ordx_si.si_mk_still_image1` |
| `SI_MkStillImage2` | 1 | ❌ | ✅ | `ordx.ordx_si.si_mk_still_image2` |
| `SI_ScoreByAvgClr` | 1 | ❌ | ✅ | `ordx.ordx_si.si_score_by_avg_clr` |
| `SI_ScoreByClrHstgr` | 1 | ❌ | ✅ | `ordx.ordx_si.si_score_by_clr_hstgr` |
| `SI_ScoreByFtrList` | 1 | ❌ | ✅ | `ordx.ordx_si.si_score_by_ftr_list` |
| `SI_ScoreByPstnlClr` | 1 | ❌ | ✅ | `ordx.ordx_si.si_score_by_pstnl_clr` |
| `SI_ScoreByTexture` | 1 | ❌ | ✅ | `ordx.ordx_si.si_score_by_texture` |
| `SI_SetAvgClrFtr` | 1 | ❌ | ✅ | `ordx.ordx_si.si_set_avg_clr_ftr` |
| `SI_SetClrHstgrFtr` | 1 | ❌ | ✅ | `ordx.ordx_si.si_set_clr_hstgr_ftr` |
| `SI_SetPstnlClrFtr` | 1 | ❌ | ✅ | `ordx.ordx_si.si_set_pstnl_clr_ftr` |
| `SI_SetTextureFtr` | 1 | ❌ | ✅ | `ordx.ordx_si.si_set_texture_ftr` |
