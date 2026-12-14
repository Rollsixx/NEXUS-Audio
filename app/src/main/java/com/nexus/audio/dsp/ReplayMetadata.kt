package com.nexus.audio.dsp

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.flac.VorbisComment

@OptIn(UnstableApi::class)
internal fun replayTags(tracks:Tracks):ReplayTags {
    val values=mutableMapOf<String,String>()
    for(group in tracks.groups) {
        if(group.type!=C.TRACK_TYPE_AUDIO)continue
        for(i in 0 until group.length) {
            if(!group.isTrackSelected(i))continue
            val metadata=group.getTrackFormat(i).metadata ?: continue
            for(j in 0 until metadata.length()) {
                when(val entry=metadata.get(j)) {
                    is VorbisComment->values[entry.key]=entry.value
                    is TextInformationFrame->if(entry.id=="TXXX")entry.description?.let { key->entry.values.firstOrNull()?.let{values[key]=it} }
                }
            }
        }
    }
    return ReplayTags.parse(values)
}
