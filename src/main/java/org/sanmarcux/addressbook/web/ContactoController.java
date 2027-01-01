package org.sanmarcux.addressbook.web;

import jakarta.validation.Valid;
import org.sanmarcux.addressbook.domain.Contacto;
import org.sanmarcux.addressbook.security.AppUserPrincipal;
import org.sanmarcux.addressbook.service.ContactoService;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.io.IOException;
import java.util.List;
import java.util.Map;

@Controller
@RequestMapping("/contactos")
public class ContactoController {

    /** Mapea el índice de columna de DataTables a la columna ordenable de BD (null = no ordenable). */
    private static final String[] ORDER_BY_INDEX =
            {null, "con_codigo", "con_nombres", "con_telefono", "con_email", "con_cumpleanos", null};

    private record Fila(int id, String codigo, String nombres, String telefono, String email, String cumpleanos) {
    }

    private final ContactoService contactoService;

    public ContactoController(ContactoService contactoService) {
        this.contactoService = contactoService;
    }

    @GetMapping
    public String lista() {
        return "contactos/lista";
    }

    /** Endpoint de datos para DataTables con procesamiento del lado servidor (también sirve de autocomplete). */
    @GetMapping(value = "/data", produces = "application/json")
    @ResponseBody
    public Map<String, Object> data(@AuthenticationPrincipal AppUserPrincipal user,
                                    @RequestParam(defaultValue = "1") int draw,
                                    @RequestParam(defaultValue = "0") int start,
                                    @RequestParam(defaultValue = "10") int length,
                                    @RequestParam(name = "search[value]", required = false) String search,
                                    @RequestParam(name = "order[0][column]", defaultValue = "0") int orderIdx,
                                    @RequestParam(name = "order[0][dir]", defaultValue = "asc") String dir) {
        boolean asc = !"desc".equalsIgnoreCase(dir);
        String orderColumn = (orderIdx >= 0 && orderIdx < ORDER_BY_INDEX.length) ? ORDER_BY_INDEX[orderIdx] : null;

        List<Fila> filas = contactoService.page(user, search, start, length, orderColumn, asc).stream()
                .map(c -> new Fila(c.getConId(), c.getConCodigo(), c.getConNombres(),
                        c.getConTelefono(), c.getConEmail(), c.getConStrcumpl()))
                .toList();
        return Map.of("draw", draw,
                "recordsTotal", contactoService.countVisible(user),
                "recordsFiltered", contactoService.countFiltered(user, search),
                "data", filas);
    }

    @GetMapping("/nuevo")
    public String nuevo(Model model) {
        Contacto contacto = new Contacto();
        contacto.setConCodigo(contactoService.nuevoCodigo());
        model.addAttribute("contacto", contacto);
        model.addAttribute("titulo", "Insertar contacto");
        return "contactos/form";
    }

    @GetMapping("/{id}/editar")
    public String editar(@PathVariable int id, @AuthenticationPrincipal AppUserPrincipal user, Model model) {
        model.addAttribute("contacto", contactoService.findForEdit(id, user));
        model.addAttribute("titulo", "Editar contacto");
        return "contactos/form";
    }

    @PostMapping
    public String guardar(@Valid @ModelAttribute("contacto") Contacto contacto,
                          BindingResult binding,
                          @RequestParam(value = "avatarFile", required = false) MultipartFile avatarFile,
                          @RequestParam(value = "quitarAvatar", defaultValue = "false") boolean quitarAvatar,
                          @AuthenticationPrincipal AppUserPrincipal user,
                          Model model,
                          RedirectAttributes redirect) throws IOException {
        if (!binding.hasErrors()) {
            byte[] avatarBytes = (avatarFile != null && !avatarFile.isEmpty()) ? avatarFile.getBytes() : null;
            try {
                contactoService.guardar(contacto, avatarBytes, quitarAvatar, user);
            } catch (DuplicateKeyException e) {
                rechazarDuplicado(e, contacto, binding);
            }
        }
        if (binding.hasErrors()) {
            model.addAttribute("titulo", contacto.getConId() == 0 ? "Insertar contacto" : "Editar contacto");
            // El navegador vacía el campo de la foto al volver al formulario.
            model.addAttribute("elegirFotoOtraVez", avatarFile != null && !avatarFile.isEmpty());
            model.addAttribute("quitarAvatar", quitarAvatar);
            return "contactos/form";
        }
        redirect.addFlashAttribute("mensaje", "Contacto guardado correctamente");
        return "redirect:/contactos";
    }

    /** MySQL nombra en el error la clave repetida (ver schema.sql). */
    private void rechazarDuplicado(DuplicateKeyException e, Contacto contacto, BindingResult binding) {
        if (String.valueOf(e.getMessage()).contains("con_email_UNIQUE")) {
            binding.rejectValue("conEmail", "duplicado", "Ya existe un contacto con ese e-mail");
        } else {
            // El usuario no puede cambiar el código en el formulario: se le da otro.
            contacto.setConCodigo(contactoService.nuevoCodigo());
            binding.rejectValue("conCodigo", "duplicado", "El código ya estaba en uso. Se generó otro: guarda de nuevo");
        }
    }

    @PostMapping("/{id}/eliminar")
    public String eliminar(@PathVariable int id, @AuthenticationPrincipal AppUserPrincipal user,
                           RedirectAttributes redirect) {
        contactoService.eliminar(id, user);
        redirect.addFlashAttribute("mensaje", "Contacto eliminado");
        return "redirect:/contactos";
    }
}
