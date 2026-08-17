package com.myinterview.repository;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/** Read model for the published, beginner-oriented technology curriculum. */
@Mapper
public interface TechKnowledgeMapper {
    @Select("select id, slug, name, category, summary, beginner_content, project_usage, related_slugs, sort_order from tech_knowledge where is_published = true order by sort_order asc, id asc")
    List<TechKnowledgeRow> findPublished();

    @Select("select id, slug, name, category, summary, beginner_content, project_usage, related_slugs, sort_order from tech_knowledge where slug = #{slug} and is_published = true")
    TechKnowledgeRow findPublishedBySlug(@Param("slug") String slug);

    class TechKnowledgeRow {
        private Long id;
        private String slug;
        private String name;
        private String category;
        private String summary;
        private String beginnerContent;
        private String projectUsage;
        private String relatedSlugs;
        private Integer sortOrder;

        public Long getId() { return id; }
        public void setId(Long id) { this.id = id; }
        public String getSlug() { return slug; }
        public void setSlug(String slug) { this.slug = slug; }
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public String getCategory() { return category; }
        public void setCategory(String category) { this.category = category; }
        public String getSummary() { return summary; }
        public void setSummary(String summary) { this.summary = summary; }
        public String getBeginnerContent() { return beginnerContent; }
        public void setBeginnerContent(String beginnerContent) { this.beginnerContent = beginnerContent; }
        public String getProjectUsage() { return projectUsage; }
        public void setProjectUsage(String projectUsage) { this.projectUsage = projectUsage; }
        public String getRelatedSlugs() { return relatedSlugs; }
        public void setRelatedSlugs(String relatedSlugs) { this.relatedSlugs = relatedSlugs; }
        public Integer getSortOrder() { return sortOrder; }
        public void setSortOrder(Integer sortOrder) { this.sortOrder = sortOrder; }
    }
}
