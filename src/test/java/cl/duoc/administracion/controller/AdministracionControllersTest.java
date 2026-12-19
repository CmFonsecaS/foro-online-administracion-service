package cl.duoc.administracion.controller;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

import cl.duoc.administracion.TokensDePrueba;
import cl.duoc.administracion.config.SecurityConfig;
import cl.duoc.administracion.dto.CategoriaRequest;
import cl.duoc.administracion.dto.CategoriaResponse;
import cl.duoc.administracion.dto.ComentarioRequest;
import cl.duoc.administracion.dto.ComentarioResponse;
import cl.duoc.administracion.dto.PublicacionRequest;
import cl.duoc.administracion.dto.PublicacionResponse;
import cl.duoc.administracion.exception.AccesoDenegadoException;
import cl.duoc.administracion.exception.ConflictoException;
import cl.duoc.administracion.exception.RecursoNoEncontradoException;
import cl.duoc.administracion.service.CategoriaService;
import cl.duoc.administracion.service.ComentarioService;
import cl.duoc.administracion.service.PublicacionService;

@WebMvcTest(properties = {
    "app.jwt.secret=" + TokensDePrueba.SECRETO,
    "app.cors.allowed-origins=http://localhost:4200"
})
@Import(SecurityConfig.class)
class AdministracionControllersTest {

    private static final String ADMIN = TokensDePrueba.bearer(1L, "admin@foro.test", "ADMIN");
    private static final String MODERADOR = TokensDePrueba.bearer(4L, "moderador@foro.test", "MODERADOR");
    private static final String USUARIO = TokensDePrueba.bearer(2L, "ana@foro.test", "USUARIO");

    private static final String CATEGORIA_JSON = """
            {"nombre": "Ciencia", "descripcion": "Temas de ciencia"}""";
    private static final String PUBLICACION_JSON = """
            {"titulo": "Titulo", "contenido": "Contenido", "idUsuario": 2, "idCategoria": 1}""";
    private static final String COMENTARIO_JSON = """
            {"contenido": "Hola", "idPublicacion": 10, "idUsuario": 2}""";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private CategoriaService categoriaService;
    @MockitoBean
    private PublicacionService publicacionService;
    @MockitoBean
    private ComentarioService comentarioService;

    // ===== Seguridad por rol =====

    @Test
    void sinTokenOConTokenInvalidoDevuelve401() throws Exception {
        mvc.perform(get("/api/categorias")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/categorias").header("Authorization", "Bearer no.es.valido"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void usuarioComunNoAccedeALaAdministracion() throws Exception {
        mvc.perform(get("/api/publicaciones").header("Authorization", USUARIO))
                .andExpect(status().isForbidden());
        mvc.perform(patch("/api/publicaciones/10/banear").header("Authorization", USUARIO))
                .andExpect(status().isForbidden());
        verifyNoInteractions(publicacionService);
    }

    @Test
    void moderadorNoPuedeCrearNiEliminar() throws Exception {
        mvc.perform(post("/api/categorias").header("Authorization", MODERADOR)
                .contentType(MediaType.APPLICATION_JSON).content(CATEGORIA_JSON))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/comentarios/5").header("Authorization", MODERADOR))
                .andExpect(status().isForbidden());
        verifyNoInteractions(categoriaService, comentarioService);
    }

    @Test
    void moderadorPuedeBanearYReactivar() throws Exception {
        when(publicacionService.banearPublicacion(10L)).thenReturn(publicacion("BANEADO"));
        when(publicacionService.reactivarPublicacion(10L)).thenReturn(publicacion("ACTIVO"));
        when(comentarioService.banearComentario(5L)).thenReturn(comentario("BANEADO"));
        when(comentarioService.reactivarComentario(5L)).thenReturn(comentario("ACTIVO"));

        moderar("/api/publicaciones/10/banear", "BANEADO");
        moderar("/api/publicaciones/10/reactivar", "ACTIVO");
        moderar("/api/comentarios/5/banear", "BANEADO");
        moderar("/api/comentarios/5/reactivar", "ACTIVO");
    }

    @Test
    void corsSoloPermiteElOrigenDelFrontend() throws Exception {
        mvc.perform(options("/api/categorias")
                .header("Origin", "http://localhost:4200")
                .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:4200"));
        mvc.perform(options("/api/categorias")
                .header("Origin", "http://otro-sitio.test")
                .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isForbidden());
    }

    // ===== CRUD del administrador =====

    @Test
    void administraCategorias() throws Exception {
        CategoriaResponse ciencia = new CategoriaResponse(1L, "Ciencia", "Temas de ciencia");
        CategoriaRequest request = new CategoriaRequest("Ciencia", "Temas de ciencia");
        when(categoriaService.listarCategorias()).thenReturn(List.of(ciencia));
        when(categoriaService.obtenerCategoriaPorId(1L)).thenReturn(ciencia);
        when(categoriaService.crearCategoria(request)).thenReturn(ciencia);
        when(categoriaService.actualizarCategoria(1L, request)).thenReturn(ciencia);

        comprobarCrud("/api/categorias", 1L, CATEGORIA_JSON, "$.nombre", "Ciencia");
        verify(categoriaService).eliminarCategoria(1L);
    }

    @Test
    void administraPublicaciones() throws Exception {
        PublicacionRequest request = new PublicacionRequest("Titulo", "Contenido", 2L, 1L);
        when(publicacionService.listarPublicaciones()).thenReturn(List.of(publicacion("ACTIVO")));
        when(publicacionService.obtenerPublicacionPorId(10L)).thenReturn(publicacion("ACTIVO"));
        when(publicacionService.crearPublicacion(request)).thenReturn(publicacion("ACTIVO"));
        when(publicacionService.actualizarPublicacion(10L, request)).thenReturn(publicacion("ACTIVO"));

        comprobarCrud("/api/publicaciones", 10L, PUBLICACION_JSON, "$.autor", "Ana Garcia");
        verify(publicacionService).eliminarPublicacion(10L);
    }

    @Test
    void administraComentarios() throws Exception {
        ComentarioRequest request = new ComentarioRequest("Hola", 10L, 2L);
        when(comentarioService.listar()).thenReturn(List.of(comentario("ACTIVO")));
        when(comentarioService.buscarPorId(5L)).thenReturn(comentario("ACTIVO"));
        when(comentarioService.crear(request)).thenReturn(comentario("ACTIVO"));
        when(comentarioService.actualizar(5L, request)).thenReturn(comentario("ACTIVO"));

        comprobarCrud("/api/comentarios", 5L, COMENTARIO_JSON, "$.contenido", "Hola");
        verify(comentarioService).eliminar(5L);
    }

    // ===== Errores en formato JSON =====

    @Test
    void datosInvalidosDevuelven400ConElDetalle() throws Exception {
        mvc.perform(post("/api/categorias").header("Authorization", ADMIN)
                .contentType(MediaType.APPLICATION_JSON).content("{\"nombre\": \" \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.nombre").value("El nombre es obligatorio"));
        verifyNoInteractions(categoriaService);
    }

    @Test
    void formatoInvalidoDevuelve400() throws Exception {
        mvc.perform(get("/api/categorias/abc").header("Authorization", ADMIN))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/categorias").header("Authorization", ADMIN)
                .contentType(MediaType.APPLICATION_JSON).content("{mal formado"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Solicitud con formato invalido"));
    }

    @Test
    void lasExcepcionesSeTraducenACodigosHttp() throws Exception {
        comprobarError(new RecursoNoEncontradoException("No existe"), HttpStatus.NOT_FOUND, "No existe");
        comprobarError(new ConflictoException("Duplicada"), HttpStatus.CONFLICT, "Duplicada");
        comprobarError(new AccesoDenegadoException("Sin permiso"), HttpStatus.FORBIDDEN, "Sin permiso");
        comprobarError(new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalido"),
                HttpStatus.BAD_REQUEST, "Invalido");
        comprobarError(new DataIntegrityViolationException("ORA-02291"), HttpStatus.CONFLICT,
                "La operacion viola una restriccion de integridad de la base de datos");
        comprobarError(new IllegalStateException("detalle interno"), HttpStatus.INTERNAL_SERVER_ERROR,
                "Ocurrio un error inesperado");
    }

    @Test
    void rutaInexistenteDevuelve404() throws Exception {
        mvc.perform(get("/api/no-existe").header("Authorization", ADMIN))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Ruta no encontrada"));
    }

    // ===== Apoyo =====

    private void moderar(String ruta, String estado) throws Exception {
        mvc.perform(patch(ruta).header("Authorization", MODERADOR))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value(estado));
    }

    private void comprobarCrud(String ruta, Long id, String json, String campo, String valor) throws Exception {
        String detalle = ruta + "/" + id;
        mvc.perform(get(ruta).header("Authorization", ADMIN))
                .andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(1)));
        mvc.perform(get(detalle).header("Authorization", ADMIN))
                .andExpect(status().isOk()).andExpect(jsonPath(campo).value(valor));
        mvc.perform(post(ruta).header("Authorization", ADMIN)
                .contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isCreated()).andExpect(jsonPath(campo).value(valor));
        mvc.perform(put(detalle).header("Authorization", ADMIN)
                .contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isOk()).andExpect(jsonPath(campo).value(valor));
        mvc.perform(delete(detalle).header("Authorization", ADMIN))
                .andExpect(status().isNoContent());
    }

    private void comprobarError(RuntimeException error, HttpStatus esperado, String mensaje) throws Exception {
        doThrow(error).when(categoriaService).obtenerCategoriaPorId(any());
        mvc.perform(get("/api/categorias/99").header("Authorization", ADMIN))
                .andExpect(status().is(esperado.value()))
                .andExpect(jsonPath("$.status").value(esperado.value()))
                .andExpect(jsonPath("$.message").value(mensaje));
    }

    private static PublicacionResponse publicacion(String estado) {
        return new PublicacionResponse(10L, "Titulo", "Contenido", 2L, "Ana Garcia", 1L, estado, null);
    }

    private static ComentarioResponse comentario(String estado) {
        return new ComentarioResponse(5L, "Hola", 10L, 2L, "Ana Garcia", estado, null);
    }
}
