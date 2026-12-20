<?xml version="1.0" encoding="UTF-8" ?>
<!--  http://www.openarchives.org/OAI/2.0/oai_dc.xsl-->
<xsl:stylesheet 
	xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
	xmlns:doc="http://www.lyncode.com/xoai"
	version="1.0">
	<xsl:output omit-xml-declaration="yes" method="xml" indent="yes" />
	
	<xsl:template match="/">
		<oai_dc:dc xmlns:oai_dc="http://www.openarchives.org/OAI/2.0/oai_dc/" 
			xmlns:dc="http://purl.org/dc/elements/1.1/" 
			xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" 
			xsi:schemaLocation="http://www.openarchives.org/OAI/2.0/oai_dc/ http://www.openarchives.org/OAI/2.0/oai_dc.xsd">
			<!-- dc.title -->
			<xsl:for-each select="doc:metadata/doc:element[@name='dc']/doc:element[@name='title']/doc:element/doc:field[@name='value']">
				<dc:title><xsl:value-of select="." /></dc:title>
			</xsl:for-each>
			<!-- dc.title.* -->
			<xsl:for-each select="doc:metadata/doc:element[@name='dc']/doc:element[@name='title']/doc:element/doc:element/doc:field[@name='value']">
				<dc:title><xsl:value-of select="." /></dc:title>
			</xsl:for-each>
			<!-- dc.creator -->
			<xsl:for-each select="doc:metadata/doc:element[@name='dc']/doc:element[@name='creator']/doc:element/doc:field[@name='value']">
				<dc:creator><xsl:value-of select="." /></dc:creator>
			</xsl:for-each>
			<!-- dc.contributor.author -->
			<xsl:for-each select="doc:metadata/doc:element[@name='dc']/doc:element[@name='contributor']/doc:element[@name='author']/doc:element/doc:field[@name='value']">
				<dc:creator><xsl:value-of select="." /></dc:creator>
			</xsl:for-each>
			<!-- dc.contributor.* (!author) -->
			<xsl:for-each select="doc:metadata/doc:element[@name='dc']/doc:element[@name='contributor']/doc:element[@name!='author']/doc:element/doc:field[@name='value']">
				<dc:contributor><xsl:value-of select="." /></dc:contributor>
			</xsl:for-each>
			<!-- dc.contributor -->
			<xsl:for-each select="doc:metadata/doc:element[@name='dc']/doc:element[@name='contributor']/doc:element/doc:field[@name='value']">
				<dc:contributor><xsl:value-of select="." /></dc:contributor>
			</xsl:for-each>
			<!-- dc.subject -->
			<xsl:for-each select="doc:metadata/doc:element[@name='dc']/doc:element[@name='subject']/doc:element/doc:field[@name='value']">
				<dc:subject><xsl:value-of select="." /></dc:subject>
			</xsl:for-each>
			<!-- dc.subject.* -->
			<xsl:for-each select="doc:metadata/doc:element[@name='dc']/doc:element[@name='subject']/doc:element/doc:element/doc:field[@name='value']">
				<dc:subject><xsl:value-of select="." /></dc:subject>
			</xsl:for-each>
			<!-- dc.description -->
			<xsl:for-each select="doc:metadata/doc:element[@name='dc']/doc:element[@name='description']/doc:element/doc:field[@name='value']">
				<dc:description><xsl:value-of select="." /></dc:description>
			</xsl:for-each>
			<!-- dc.description.* (not provenance)-->
			<xsl:for-each select="doc:metadata/doc:element[@name='dc']/doc:element[@name='description']/doc:element[@name!='provenance']/doc:element/doc:field[@name='value']">
				<dc:description><xsl:value-of select="." /></dc:description>
			</xsl:for-each>
			<!-- dc.date.issued first: CitacePRO takes the first dc:date as the date of publication
			     (it printed dc.date.accessioned, e.g. 2021-03-04T17:53:58Z, for JČU's items) -->
			<xsl:for-each select="doc:metadata/doc:element[@name='dc']/doc:element[@name='date']/doc:element[@name='issued']/doc:element/doc:field[@name='value']">
				<dc:date><xsl:value-of select="." /></dc:date>
			</xsl:for-each>
			<!-- dc.date -->
			<xsl:for-each select="doc:metadata/doc:element[@name='dc']/doc:element[@name='date']/doc:element/doc:field[@name='value']">
				<dc:date><xsl:value-of select="." /></dc:date>
			</xsl:for-each>
			<!-- dc.date.* (not issued: above) -->
			<xsl:for-each select="doc:metadata/doc:element[@name='dc']/doc:element[@name='date']/doc:element[@name!='issued']/doc:element/doc:field[@name='value']">
				<dc:date><xsl:value-of select="." /></dc:date>
			</xsl:for-each>
			<!-- dc.type -->
			<xsl:for-each select="doc:metadata/doc:element[@name='dc']/doc:element[@name='type']/doc:element/doc:field[@name='value']">
				<dc:type><xsl:value-of select="." /></dc:type>
			</xsl:for-each>
			<!-- dc.type.* -->
			<xsl:for-each select="doc:metadata/doc:element[@name='dc']/doc:element[@name='type']/doc:element/doc:element/doc:field[@name='value']">
				<dc:type><xsl:value-of select="." /></dc:type>
			</xsl:for-each>
			<!-- The source of an article or a paper as one citation line, as CitacePRO reads it
			     (the same as on MENDELU, dataquest-dev/DSpace#1312):
			     "Journal. 2019, vol. 73, č. 1, s. 42-59." Only for an item with a source
			     (dc.relation.ispartof); volume and issue from oaire.citation.volume/issue, or from
			     JČU's older "Journal, volume 73, issue: 1"; pages from dc.format when it is a page
			     range ("p. 42-59", "42-59"), else oaire.citation.startPage/endPage; a part without
			     a value is left out. The first non-empty value of each field counts. -->
			<xsl:variable name="ispartof" select="normalize-space((doc:metadata/doc:element[@name='dc']/doc:element[@name='relation']/doc:element[@name='ispartof']/doc:element/doc:field[@name='value'][normalize-space(.) != ''])[1])" />
			<xsl:if test="$ispartof != ''">
				<xsl:variable name="journal">
					<xsl:choose>
						<xsl:when test="contains($ispartof, ', volume ')"><xsl:value-of select="normalize-space(substring-before($ispartof, ', volume '))" /></xsl:when>
						<xsl:when test="contains($ispartof, ', issue: ')"><xsl:value-of select="normalize-space(substring-before($ispartof, ', issue: '))" /></xsl:when>
						<xsl:otherwise><xsl:value-of select="$ispartof" /></xsl:otherwise>
					</xsl:choose>
				</xsl:variable>
				<xsl:variable name="oaireVolume" select="normalize-space((doc:metadata/doc:element[@name='oaire']/doc:element[@name='citation']/doc:element[@name='volume']/doc:element/doc:field[@name='value'][normalize-space(.) != ''])[1])" />
				<xsl:variable name="oaireIssue" select="normalize-space((doc:metadata/doc:element[@name='oaire']/doc:element[@name='citation']/doc:element[@name='issue']/doc:element/doc:field[@name='value'][normalize-space(.) != ''])[1])" />
				<xsl:variable name="afterVolume" select="substring-after($ispartof, ', volume ')" />
				<xsl:variable name="afterIssue" select="substring-after($ispartof, ', issue: ')" />
				<xsl:variable name="volume">
					<xsl:choose>
						<xsl:when test="$oaireVolume != ''"><xsl:value-of select="$oaireVolume" /></xsl:when>
						<xsl:when test="contains($afterVolume, ',')"><xsl:value-of select="normalize-space(substring-before($afterVolume, ','))" /></xsl:when>
						<xsl:otherwise><xsl:value-of select="normalize-space($afterVolume)" /></xsl:otherwise>
					</xsl:choose>
				</xsl:variable>
				<xsl:variable name="issue">
					<xsl:choose>
						<xsl:when test="$oaireIssue != ''"><xsl:value-of select="$oaireIssue" /></xsl:when>
						<xsl:when test="contains($afterIssue, ',')"><xsl:value-of select="normalize-space(substring-before($afterIssue, ','))" /></xsl:when>
						<xsl:otherwise><xsl:value-of select="normalize-space($afterIssue)" /></xsl:otherwise>
					</xsl:choose>
				</xsl:variable>
				<xsl:variable name="format" select="normalize-space((doc:metadata/doc:element[@name='dc']/doc:element[@name='format']/doc:element/doc:field[@name='value'][normalize-space(.) != ''])[1])" />
				<xsl:variable name="formatPages">
					<xsl:choose>
						<xsl:when test="starts-with($format, 'p. ')"><xsl:value-of select="normalize-space(substring-after($format, 'p. '))" /></xsl:when>
						<xsl:otherwise><xsl:value-of select="$format" /></xsl:otherwise>
					</xsl:choose>
				</xsl:variable>
				<xsl:variable name="startPage" select="normalize-space((doc:metadata/doc:element[@name='oaire']/doc:element[@name='citation']/doc:element[@name='startPage']/doc:element/doc:field[@name='value'][normalize-space(.) != ''])[1])" />
				<xsl:variable name="endPage" select="normalize-space((doc:metadata/doc:element[@name='oaire']/doc:element[@name='citation']/doc:element[@name='endPage']/doc:element/doc:field[@name='value'][normalize-space(.) != ''])[1])" />
				<xsl:variable name="pages">
					<xsl:choose>
						<!-- a page range: digits, dashes, commas and spaces only, at least one digit -->
						<xsl:when test="$formatPages != '' and translate($formatPages, '0123456789-–, ', '') = '' and translate($formatPages, '0123456789', '') != $formatPages"><xsl:value-of select="$formatPages" /></xsl:when>
						<xsl:when test="$startPage != '' and $endPage != ''"><xsl:value-of select="concat($startPage, '-', $endPage)" /></xsl:when>
						<xsl:otherwise><xsl:value-of select="$startPage" /></xsl:otherwise>
					</xsl:choose>
				</xsl:variable>
				<xsl:variable name="year" select="substring(normalize-space((doc:metadata/doc:element[@name='dc']/doc:element[@name='date']/doc:element[@name='issued']/doc:element/doc:field[@name='value'][normalize-space(.) != ''])[1]), 1, 4)" />
				<xsl:variable name="body">
					<xsl:value-of select="$journal" />
					<xsl:if test="$year != ''">
						<!-- "Proceedings." already ends with its period -->
						<xsl:if test="substring($journal, string-length($journal)) != '.'"><xsl:text>.</xsl:text></xsl:if>
						<xsl:text> </xsl:text><xsl:value-of select="$year" />
					</xsl:if>
					<xsl:if test="$volume != ''"><xsl:text>, vol. </xsl:text><xsl:value-of select="$volume" /></xsl:if>
					<xsl:if test="$issue != ''"><xsl:text>, č. </xsl:text><xsl:value-of select="$issue" /></xsl:if>
					<xsl:if test="$pages != ''"><xsl:text>, s. </xsl:text><xsl:value-of select="$pages" /></xsl:if>
				</xsl:variable>
				<dc:identifier>
					<xsl:value-of select="$body" />
					<xsl:if test="substring($body, string-length($body)) != '.'"><xsl:text>.</xsl:text></xsl:if>
				</dc:identifier>
			</xsl:if>
			<!-- dc.identifier -->
			<xsl:for-each select="doc:metadata/doc:element[@name='dc']/doc:element[@name='identifier']/doc:element/doc:field[@name='value']">
				<dc:identifier><xsl:value-of select="." /></dc:identifier>
			</xsl:for-each>
			<!-- dc.identifier.* -->
			<xsl:for-each select="doc:metadata/doc:element[@name='dc']/doc:element[@name='identifier']/doc:element/doc:element/doc:field[@name='value']">
				<dc:identifier><xsl:value-of select="." /></dc:identifier>
			</xsl:for-each>
			<!-- dc.language -->
			<xsl:for-each select="doc:metadata/doc:element[@name='dc']/doc:element[@name='language']/doc:element/doc:field[@name='value']">
				<dc:language><xsl:value-of select="." /></dc:language>
			</xsl:for-each>
			<!-- dc.language.* -->
			<xsl:for-each select="doc:metadata/doc:element[@name='dc']/doc:element[@name='language']/doc:element/doc:element/doc:field[@name='value']">
				<dc:language><xsl:value-of select="." /></dc:language>
			</xsl:for-each>
			<!-- dc.relation -->
			<xsl:for-each select="doc:metadata/doc:element[@name='dc']/doc:element[@name='relation']/doc:element/doc:field[@name='value']">
				<dc:relation><xsl:value-of select="." /></dc:relation>
			</xsl:for-each>
			<!-- dc.relation.* -->
			<xsl:for-each select="doc:metadata/doc:element[@name='dc']/doc:element[@name='relation']/doc:element/doc:element/doc:field[@name='value']">
				<dc:relation><xsl:value-of select="." /></dc:relation>
			</xsl:for-each>
			<!-- dc.rights -->
			<xsl:for-each select="doc:metadata/doc:element[@name='dc']/doc:element[@name='rights']/doc:element/doc:field[@name='value']">
				<dc:rights><xsl:value-of select="." /></dc:rights>
			</xsl:for-each>
			<!-- dc.rights.* -->
			<xsl:for-each select="doc:metadata/doc:element[@name='dc']/doc:element[@name='rights']/doc:element/doc:element/doc:field[@name='value']">
				<dc:rights><xsl:value-of select="." /></dc:rights>
			</xsl:for-each>
			<!-- dc.format -->
			<xsl:for-each select="doc:metadata/doc:element[@name='dc']/doc:element[@name='format']/doc:element/doc:field[@name='value']">
				<dc:format><xsl:value-of select="." /></dc:format>
			</xsl:for-each>
			<!-- dc.format.* -->
			<xsl:for-each select="doc:metadata/doc:element[@name='dc']/doc:element[@name='format']/doc:element/doc:element/doc:field[@name='value']">
				<dc:format><xsl:value-of select="." /></dc:format>
			</xsl:for-each>
			<!-- ? -->
			<xsl:for-each select="doc:metadata/doc:element[@name='bundles']/doc:element[@name='bundle']/doc:field[@name='name'][text()='ORIGINAL']/../doc:element[@name='bitstreams']/doc:element[@name='bitstream']/doc:field[@name='format']">
				<dc:format><xsl:value-of select="." /></dc:format>
			</xsl:for-each>
			<!-- dc.coverage -->
			<xsl:for-each select="doc:metadata/doc:element[@name='dc']/doc:element[@name='coverage']/doc:element/doc:field[@name='value']">
				<dc:coverage><xsl:value-of select="." /></dc:coverage>
			</xsl:for-each>
			<!-- dc.coverage.* -->
			<xsl:for-each select="doc:metadata/doc:element[@name='dc']/doc:element[@name='coverage']/doc:element/doc:element/doc:field[@name='value']">
				<dc:coverage><xsl:value-of select="." /></dc:coverage>
			</xsl:for-each>
			<!-- dc.publisher -->
			<xsl:for-each select="doc:metadata/doc:element[@name='dc']/doc:element[@name='publisher']/doc:element/doc:field[@name='value']">
				<dc:publisher><xsl:value-of select="." /></dc:publisher>
			</xsl:for-each>
			<!-- dc.publisher.* -->
			<xsl:for-each select="doc:metadata/doc:element[@name='dc']/doc:element[@name='publisher']/doc:element/doc:element/doc:field[@name='value']">
				<dc:publisher><xsl:value-of select="." /></dc:publisher>
			</xsl:for-each>
			<!-- dc.source -->
			<xsl:for-each select="doc:metadata/doc:element[@name='dc']/doc:element[@name='source']/doc:element/doc:field[@name='value']">
				<dc:source><xsl:value-of select="." /></dc:source>
			</xsl:for-each>
			<!-- dc.source.* -->
			<xsl:for-each select="doc:metadata/doc:element[@name='dc']/doc:element[@name='source']/doc:element/doc:element/doc:field[@name='value']">
				<dc:source><xsl:value-of select="." /></dc:source>
			</xsl:for-each>
		</oai_dc:dc>
	</xsl:template>
</xsl:stylesheet>
