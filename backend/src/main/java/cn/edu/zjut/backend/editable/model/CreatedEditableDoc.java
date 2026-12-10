package cn.edu.zjut.backend.editable.model;

import cn.edu.zjut.backend.editable.entity.EditableDoc;
import cn.edu.zjut.backend.editable.entity.EditableDocVersion;

public record CreatedEditableDoc(EditableDoc doc, EditableDocVersion version) {
}
