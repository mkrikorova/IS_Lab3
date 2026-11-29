package ru.itmo.spacemarine.controller;

import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import ru.itmo.spacemarine.dto.ImportOperationDto;
import ru.itmo.spacemarine.dto.PageDto;
import ru.itmo.spacemarine.service.ImportHistoryService;
import ru.itmo.spacemarine.storage.ImportObjectStore;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * GET /api/imports?page=0&size=20 — история импорта (новые сверху).
 * Обычный пользователь видит свои операции, администратор — все.
 * Сама загрузка файла: POST /api/imports/upload (web.ImportUploadServlet).
 */
@Path("/imports")
@RequestScoped
@Produces(MediaType.APPLICATION_JSON)
public class ImportController {

    @Inject
    private ImportHistoryService history;
    @Inject
    private ImportObjectStore objects;

    @GET
    public PageDto<ImportOperationDto> list(@QueryParam("page") @DefaultValue("0") int page,
                                            @QueryParam("size") @DefaultValue("20") int size) {
        return history.page(page, size);
    }
    @GET
    @Path("/{id}/file")
    @Produces(MediaType.APPLICATION_OCTET_STREAM)
    public Response download(@PathParam("id") int id) {
        ImportHistoryService.FileReference file = history.file(id);
        String name = file.fileName() == null ? "import-" + id + ".json" : file.fileName();
        String encoded = URLEncoder.encode(name, StandardCharsets.UTF_8).replace("+", "%20").replace("*", "%2A");
        return Response.ok(objects.download(file.key()), MediaType.APPLICATION_OCTET_STREAM_TYPE)
                .header("Content-Disposition", "attachment; filename*=UTF-8''" + encoded)
                .header("Cache-Control", "private, no-store")
                .build();
    }
}
