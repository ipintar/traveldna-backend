package com.traveldna.backend.service;
import com.traveldna.backend.entity.ActivityAttachment;
import com.traveldna.backend.model.AttachmentResponse;
import com.traveldna.backend.model.TripChanged;
import com.traveldna.backend.repository.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
@Service @RequiredArgsConstructor @Transactional(readOnly=true)
public class AttachmentService {
    public static final int MAX_FILE_BYTES=5*1024*1024;
    private final TripAccess access;
    private final ActivityRepository activities;
    private final AttachmentRepository repository;
    private final AttachmentContentRepository content;
    private final ApplicationEventPublisher events;
    public record Download(AttachmentResponse metadata,byte[] data) {}
    public List<AttachmentResponse> list(UUID trip,UUID activity) {
        access.requireReadable(trip); requireActivity(trip,activity);
        return repository.items(trip,activity,PageRequest.ofSize(10));
    }
    @Transactional
    public AttachmentResponse upload(UUID trip,UUID activity,MultipartFile file) {
        access.requireEditableForUpdate(trip); requireActivity(trip,activity);
        if(file.getSize()<1 || file.getSize()>MAX_FILE_BYTES) throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE,"Files must be 1 byte to 5 MiB");
        var usage=repository.usage(trip);
        if(usage.count()>=10 || usage.bytes()+file.getSize()>20L*1024*1024) throw new ResponseStatusException(HttpStatus.CONFLICT,"Trip limit is 10 files and 20 MiB");
        byte[] bytes;
        try { bytes=file.getBytes(); } catch(IOException failure) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Could not read file"); }
        if(bytes.length!=file.getSize()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid file size");
        String mime=type(bytes);
        String filename=safeFilename(file.getOriginalFilename(),mime);
        var item=repository.saveAndFlush(new ActivityAttachment(trip,activity,filename,mime,bytes.length));
        content.insert(item.getId(),bytes);
        events.publishEvent(new TripChanged(trip)); return AttachmentResponse.from(item);
    }
    public Download download(UUID trip,UUID activity,UUID id) {
        access.requireReadable(trip); requireActivity(trip,activity);
        var item=requireItem(trip,activity,id);
        return new Download(AttachmentResponse.from(item),content.read(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"File not found")));
    }
    @Transactional
    public void delete(UUID trip,UUID activity,UUID id) {
        access.requireEditableForUpdate(trip); requireActivity(trip,activity);
        repository.delete(requireItem(trip,activity,id)); events.publishEvent(new TripChanged(trip));
    }
    private ActivityAttachment requireItem(UUID trip,UUID activity,UUID id) {
        return repository.findByIdAndTripIdAndActivityId(id,trip,activity).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Attachment not found"));
    }
    private void requireActivity(UUID trip,UUID activity) {
        if(!activities.existsByIdAndTripId(activity,trip)) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Activity not found");
    }
    private String type(byte[] b) {
        if(b.length>=5 && new String(b,0,5,StandardCharsets.US_ASCII).equals("%PDF-")) return "application/pdf";
        if(b.length>=8 && Arrays.equals(Arrays.copyOf(b,8),new byte[]{(byte)137,80,78,71,13,10,26,10})) return "image/png";
        if(b.length>=3 && (b[0]&255)==255 && (b[1]&255)==216 && (b[2]&255)==255) return "image/jpeg";
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Choose a PDF, PNG or JPEG file");
    }
    private String safeFilename(String supplied,String mime) {
        String base=supplied==null?"attachment":supplied.replace('\\','/');
        base=base.substring(base.lastIndexOf('/')+1).replaceAll("[\\p{Cntrl}\\p{Cf}]","_");
        int dot=base.lastIndexOf('.'); if(dot>0) base=base.substring(0,dot);
        if(base.isBlank()) base="attachment";
        if(base.length()>100) base=base.substring(0,100);
        return base+(mime.equals("application/pdf")?".pdf":mime.equals("image/png")?".png":".jpg");
    }
}
