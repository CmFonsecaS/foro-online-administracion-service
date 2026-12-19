package cl.duoc.administracion.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import cl.duoc.administracion.dto.CategoriaRequest;
import cl.duoc.administracion.dto.ComentarioRequest;
import cl.duoc.administracion.dto.PublicacionRequest;
import cl.duoc.administracion.exception.ConflictoException;
import cl.duoc.administracion.exception.RecursoNoEncontradoException;
import cl.duoc.administracion.model.Categoria;
import cl.duoc.administracion.model.Comentario;
import cl.duoc.administracion.model.Publicacion;
import cl.duoc.administracion.repository.CategoriaRepository;
import cl.duoc.administracion.repository.ComentarioRepository;
import cl.duoc.administracion.repository.PublicacionRepository;

class AdministracionServiceImplTest {

    private CategoriaRepository categoriaRepository;
    private PublicacionRepository publicacionRepository;
    private ComentarioRepository comentarioRepository;

    private CategoriaServiceImpl categoriaService;
    private PublicacionServiceImpl publicacionService;
    private ComentarioServiceImpl comentarioService;

    @BeforeEach
    void setUp() {
        categoriaRepository = mock(CategoriaRepository.class);
        publicacionRepository = mock(PublicacionRepository.class);
        comentarioRepository = mock(ComentarioRepository.class);

        categoriaService = new CategoriaServiceImpl(categoriaRepository);
        publicacionService = new PublicacionServiceImpl(publicacionRepository, categoriaRepository);
        comentarioService = new ComentarioServiceImpl(comentarioRepository, publicacionRepository);

        when(categoriaRepository.save(any(Categoria.class))).thenAnswer(i -> i.getArgument(0));
        when(publicacionRepository.save(any(Publicacion.class))).thenAnswer(i -> i.getArgument(0));
        when(comentarioRepository.save(any(Comentario.class))).thenAnswer(i -> i.getArgument(0));
    }

    // ===== Categorias =====

    @Test
    void categoriaInexistenteLanza404() {
        when(categoriaRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(RecursoNoEncontradoException.class,
                () -> categoriaService.obtenerCategoriaPorId(99L));
    }

    @Test
    void categoriaDuplicadaLanza409() {
        when(categoriaRepository.existsByNombre("Tecnologia")).thenReturn(true);

        assertThrows(ConflictoException.class,
                () -> categoriaService.crearCategoria(new CategoriaRequest("Tecnologia", "Duplicada")));
    }

    @Test
    void eliminarCategoriaConPublicacionesLanza409() {
        Categoria categoria = new Categoria("Tecnologia", "Con publicaciones");
        when(categoriaRepository.findById(1L)).thenReturn(Optional.of(categoria));
        doThrow(new DataIntegrityViolationException("FK")).when(categoriaRepository).flush();

        assertThrows(ConflictoException.class, () -> categoriaService.eliminarCategoria(1L));
    }

    // ===== Publicaciones =====

    @Test
    void banearYReactivarPublicacion() {
        Publicacion publicacion = new Publicacion("Titulo", "Contenido", 2L, 1L);
        when(publicacionRepository.findById(1L)).thenReturn(Optional.of(publicacion));

        assertEquals("BANEADO", publicacionService.banearPublicacion(1L).estado());
        assertEquals("ACTIVO", publicacionService.reactivarPublicacion(1L).estado());
    }

    @Test
    void crearPublicacionEnCategoriaInexistenteLanza404() {
        when(categoriaRepository.existsById(99L)).thenReturn(false);

        assertThrows(RecursoNoEncontradoException.class, () -> publicacionService.crearPublicacion(
                new PublicacionRequest("Titulo", "Contenido", 2L, 99L)));
    }

    // ===== Comentarios =====

    @Test
    void banearComentario() {
        Comentario comentario = new Comentario("Comentario ofensivo", 1L, 3L);
        when(comentarioRepository.findById(5L)).thenReturn(Optional.of(comentario));

        assertEquals("BANEADO", comentarioService.banearComentario(5L).estado());
    }

    @Test
    void comentarPublicacionInexistenteLanza404() {
        when(publicacionRepository.existsById(99L)).thenReturn(false);

        assertThrows(RecursoNoEncontradoException.class,
                () -> comentarioService.crear(new ComentarioRequest("Hola", 99L, 2L)));
    }

    // ===== Operaciones CRUD =====

    @Test
    void creaListaYConsultaCategorias() {
        Categoria ciencia = categoria(1L, "Ciencia");
        when(categoriaRepository.findAll()).thenReturn(List.of(ciencia));
        when(categoriaRepository.findById(1L)).thenReturn(Optional.of(ciencia));

        assertEquals("Arte", categoriaService.crearCategoria(new CategoriaRequest("Arte", "Temas")).nombre());
        assertEquals(1, categoriaService.listarCategorias().size());
        assertEquals("Ciencia", categoriaService.obtenerCategoriaPorId(1L).nombre());
    }

    @Test
    void actualizarCategoriaPermiteConservarSuNombre() {
        Categoria ciencia = categoria(1L, "Ciencia");
        when(categoriaRepository.findById(1L)).thenReturn(Optional.of(ciencia));
        when(categoriaRepository.findByNombre("Ciencia")).thenReturn(Optional.of(ciencia));

        assertEquals("Nueva descripcion", categoriaService.actualizarCategoria(
                1L, new CategoriaRequest("Ciencia", "Nueva descripcion")).descripcion());
    }

    @Test
    void actualizarCategoriaConNombreDeOtraLanza409() {
        when(categoriaRepository.findById(1L)).thenReturn(Optional.of(categoria(1L, "Ciencia")));
        when(categoriaRepository.findByNombre("Arte")).thenReturn(Optional.of(categoria(2L, "Arte")));

        assertThrows(ConflictoException.class,
                () -> categoriaService.actualizarCategoria(1L, new CategoriaRequest("Arte", "")));
    }

    @Test
    void eliminarCategoriaSinPublicaciones() {
        Categoria ciencia = categoria(1L, "Ciencia");
        when(categoriaRepository.findById(1L)).thenReturn(Optional.of(ciencia));

        categoriaService.eliminarCategoria(1L);

        verify(categoriaRepository).delete(ciencia);
    }

    @Test
    void creaListaYActualizaPublicaciones() {
        Publicacion existente = new Publicacion("Titulo", "Contenido", 2L, 1L);
        existente.setIdPublicacion(10L);
        when(categoriaRepository.existsById(1L)).thenReturn(true);
        when(publicacionRepository.findAll()).thenReturn(List.of(existente));
        when(publicacionRepository.findById(10L)).thenReturn(Optional.of(existente));

        assertEquals("ACTIVO", publicacionService.crearPublicacion(
                new PublicacionRequest("Otro", "Contenido", 2L, 1L)).estado());
        assertEquals(1, publicacionService.listarPublicaciones().size());
        assertEquals(10L, publicacionService.obtenerPublicacionPorId(10L).idPublicacion());
        assertEquals("Editado", publicacionService.actualizarPublicacion(
                10L, new PublicacionRequest("Editado", "Contenido", 2L, 1L)).titulo());
    }

    @Test
    void eliminarPublicacionConComentariosLanza409() {
        Publicacion publicacion = new Publicacion("Titulo", "Contenido", 2L, 1L);
        when(publicacionRepository.findById(10L)).thenReturn(Optional.of(publicacion));

        publicacionService.eliminarPublicacion(10L);
        verify(publicacionRepository).delete(publicacion);

        doThrow(new DataIntegrityViolationException("FK")).when(publicacionRepository).flush();
        assertThrows(ConflictoException.class, () -> publicacionService.eliminarPublicacion(10L));
    }

    @Test
    void publicacionInexistenteLanza404() {
        when(publicacionRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(RecursoNoEncontradoException.class, () -> publicacionService.banearPublicacion(99L));
    }

    @Test
    void creaListaActualizaYEliminaComentarios() {
        Comentario existente = new Comentario("Hola", 10L, 2L);
        existente.setIdComentario(5L);
        when(publicacionRepository.existsById(10L)).thenReturn(true);
        when(comentarioRepository.findAll()).thenReturn(List.of(existente));
        when(comentarioRepository.findById(5L)).thenReturn(Optional.of(existente));

        assertEquals("ACTIVO", comentarioService.crear(new ComentarioRequest("Nuevo", 10L, 2L)).estado());
        assertEquals(1, comentarioService.listar().size());
        assertEquals(5L, comentarioService.buscarPorId(5L).idComentario());
        assertEquals("Editado", comentarioService.actualizar(
                5L, new ComentarioRequest("Editado", 10L, 2L)).contenido());

        comentarioService.eliminar(5L);
        verify(comentarioRepository).delete(existente);
    }

    @Test
    void reactivarComentarioBaneado() {
        Comentario comentario = new Comentario("Hola", 10L, 2L);
        comentario.setEstado("BANEADO");
        when(comentarioRepository.findById(5L)).thenReturn(Optional.of(comentario));

        assertEquals("ACTIVO", comentarioService.reactivarComentario(5L).estado());
    }

    @Test
    void comentarioInexistenteLanza404() {
        when(comentarioRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(RecursoNoEncontradoException.class, () -> comentarioService.eliminar(99L));
    }

    private static Categoria categoria(Long id, String nombre) {
        Categoria categoria = new Categoria(nombre, "Descripcion");
        categoria.setIdCategoria(id);
        return categoria;
    }
}
